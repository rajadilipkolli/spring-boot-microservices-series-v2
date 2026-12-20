package com.example.retailstore.webapp.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.common.multitenancy.TenantContext;
import com.example.retailstore.webapp.clients.customer.CustomerRequest;
import com.example.retailstore.webapp.clients.customer.CustomerResponse;
import com.example.retailstore.webapp.clients.customer.CustomerServiceClient;
import com.example.retailstore.webapp.exception.InvalidRequestException;
import com.example.retailstore.webapp.exception.UserAlreadyExistsException;
import com.example.retailstore.webapp.model.request.RegistrationRequest;
import com.example.retailstore.webapp.model.request.TenantOnboardingRequest;
import com.example.retailstore.webapp.model.response.UserSummary;
import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class UserRegistrationServiceTest {

    private static final String TEST_USERNAME = "testuser";
    private static final String TEST_EMAIL = "test@example.com";
    private static final String TEST_PASSWORD = "AbcXyz@123";

    @Mock
    private IdentityProviderPort registrationService;

    @Mock
    private CustomerServiceClient customerServiceClient;

    private UserRegistrationService userRegistrationService;

    @BeforeEach
    void setUp() {
        userRegistrationService = new UserRegistrationService(registrationService, customerServiceClient, "shop-a");
    }

    @Test
    void pagedSearchAllowsLargestIntOffset() {
        userRegistrationService.searchUsers("test", Integer.MAX_VALUE, 1);

        verify(registrationService).searchUsers("test", Integer.MAX_VALUE, 1);
    }

    @Test
    void pagedSearchRejectsOffsetThatWouldOverflow() {
        assertThatThrownBy(() -> userRegistrationService.searchUsers("test", Integer.MAX_VALUE, 50))
                .isInstanceOf(InvalidRequestException.class);

        verifyNoInteractions(registrationService);
    }

    private static RegistrationRequest validRegistrationRequest() {
        return new RegistrationRequest(
                TEST_USERNAME,
                TEST_EMAIL,
                "Test",
                "User",
                TEST_PASSWORD,
                9848022334L,
                "junitAddress",
                null,
                "Test City",
                "Test State",
                "12345",
                "Test Country");
    }

    @Test
    void shouldRegisterUserAndCustomerSuccessfully() {
        when(customerServiceClient.getOrCreateCustomer(any(CustomerRequest.class)))
                .thenAnswer(invocation -> {
                    assertThat(TenantContext.getTenantId()).contains("shop-a");
                    return new CustomerResponse(
                            1L,
                            TEST_USERNAME,
                            TEST_EMAIL,
                            "9848022334",
                            "junitAddress",
                            null,
                            "Test City",
                            "Test State",
                            "12345",
                            "Test Country",
                            BigDecimal.valueOf(10_000));
                });

        CustomerResponse response = TenantContext.callWithTenant(
                "caller", () -> userRegistrationService.registerUserAndCustomer(validRegistrationRequest()));

        assertThat(response).isNotNull();
        assertThat(response.customerId()).isEqualTo(1L);
        verify(registrationService).registerUserAndReturnId(any(RegistrationRequest.class), eq("shop-a"));
        verify(customerServiceClient).getOrCreateCustomer(any(CustomerRequest.class));
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 409})
    void shouldCompensateConfirmedCustomerRejectionAndPropagateOriginalException(int status) {
        var failure = new HttpClientErrorException(HttpStatus.valueOf(status));
        when(customerServiceClient.getOrCreateCustomer(any(CustomerRequest.class)))
                .thenThrow(failure);

        assertThatThrownBy(() -> userRegistrationService.registerUserAndCustomer(validRegistrationRequest()))
                .isSameAs(failure);

        verify(registrationService).registerUserAndReturnId(any(RegistrationRequest.class), eq("shop-a"));
        verify(registrationService).deleteUserByUsername(TEST_USERNAME);
    }

    @ParameterizedTest
    @MethodSource("indeterminateCustomerFailures")
    void shouldPreserveKeycloakUserAndPropagateOriginalException(RuntimeException failure) {
        when(customerServiceClient.getOrCreateCustomer(any(CustomerRequest.class)))
                .thenThrow(failure);

        assertThatThrownBy(() -> userRegistrationService.registerUserAndCustomer(validRegistrationRequest()))
                .isSameAs(failure);

        verify(registrationService).registerUserAndReturnId(any(RegistrationRequest.class), eq("shop-a"));
        verify(registrationService, never()).deleteUserByUsername(any());
    }

    @Test
    void shouldOnboardTenantUsingAuthenticatedCustomerClient() {
        TenantOnboardingRequest request = new TenantOnboardingRequest(
                "acme-corp",
                TEST_USERNAME,
                TEST_EMAIL,
                "Test",
                "User",
                TEST_PASSWORD,
                9848022334L,
                "junitAddress",
                null,
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                BigDecimal.valueOf(25_000));

        when(customerServiceClient.createTenantCustomer(any(CustomerRequest.class)))
                .thenAnswer(invocation -> {
                    assertThat(TenantContext.getTenantId()).contains("acme-corp");
                    return new CustomerResponse(
                            2L,
                            TEST_USERNAME,
                            TEST_EMAIL,
                            "9848022334",
                            "junitAddress",
                            null,
                            "Test City",
                            "Test State",
                            "12345",
                            "Test Country",
                            BigDecimal.valueOf(25_000));
                });

        CustomerResponse response = userRegistrationService.onboardTenant(request);

        assertThat(response).isNotNull();
        assertThat(response.customerId()).isEqualTo(2L);
        verify(registrationService).registerUserAndReturnId(any(RegistrationRequest.class), eq("acme-corp"));
        verify(customerServiceClient).createTenantCustomer(any(CustomerRequest.class));
        verify(customerServiceClient, never()).getOrCreateCustomer(any(CustomerRequest.class));
    }

    @Test
    void shouldCompensateOnUnauthorizedDuringTenantOnboarding() {
        TenantOnboardingRequest request = new TenantOnboardingRequest(
                "acme-corp",
                TEST_USERNAME,
                TEST_EMAIL,
                "Test",
                "User",
                TEST_PASSWORD,
                9848022334L,
                "junitAddress",
                null,
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                BigDecimal.valueOf(25_000));

        var failure = new HttpClientErrorException(HttpStatus.UNAUTHORIZED);
        when(customerServiceClient.createTenantCustomer(any(CustomerRequest.class)))
                .thenThrow(failure);

        assertThatThrownBy(() -> userRegistrationService.onboardTenant(request)).isSameAs(failure);

        verify(registrationService).registerUserAndReturnId(any(RegistrationRequest.class), eq("acme-corp"));
        verify(registrationService).deleteUserByUsername(TEST_USERNAME);
        verify(customerServiceClient, never()).getOrCreateCustomer(any(CustomerRequest.class));
    }

    @Test
    void shouldReassignUserTenant() {
        userRegistrationService.reassignUserTenant(TEST_USERNAME, "new-tenant");

        verify(registrationService).updateUserTenant(TEST_USERNAME, "new-tenant");
    }

    @Test
    void shouldDeleteByImmutableUserIdWhenCompensating() {
        var failure = new HttpClientErrorException(HttpStatus.UNAUTHORIZED);
        when(registrationService.registerUserAndReturnId(any(RegistrationRequest.class), eq("shop-a")))
                .thenReturn("kc-user-id-123");
        when(customerServiceClient.getOrCreateCustomer(any(CustomerRequest.class)))
                .thenThrow(failure);

        assertThatThrownBy(() -> userRegistrationService.registerUserAndCustomer(validRegistrationRequest()))
                .isSameAs(failure);

        verify(registrationService).deleteUserById("kc-user-id-123");
        verify(registrationService, never()).deleteUserByUsername(any());
    }

    @Test
    void shouldReturnPerUserOutcomesOnPartialBulkReassignmentFailure() {
        Mockito.doNothing().when(registrationService).updateUserTenant("alice", "tenant-b");
        Mockito.doThrow(new RuntimeException("not found"))
                .when(registrationService)
                .updateUserTenant("missing-user", "tenant-b");

        UserRegistrationService.BulkReassignmentResult result =
                userRegistrationService.reassignUsersTenant(List.of("alice", "missing-user"), "tenant-b");

        assertThat(result.updated()).containsExactly("alice");
        assertThat(result.failed()).containsOnlyKeys("missing-user");
    }

    @Test
    void shouldRejectOnboardingWhenPaymentServiceWritesDifferentTenant() {
        TenantOnboardingRequest request = new TenantOnboardingRequest(
                "acme-corp",
                TEST_USERNAME,
                TEST_EMAIL,
                "Test",
                "User",
                TEST_PASSWORD,
                9848022334L,
                "junitAddress",
                null,
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                BigDecimal.valueOf(25_000));

        when(customerServiceClient.createTenantCustomer(any(CustomerRequest.class)))
                .thenReturn(new CustomerResponse(
                        2L,
                        TEST_USERNAME,
                        TEST_EMAIL,
                        "9848022334",
                        "junitAddress",
                        null,
                        "Test City",
                        "Test State",
                        "12345",
                        "Test Country",
                        BigDecimal.valueOf(25_000),
                        "default"));

        assertThatThrownBy(() -> userRegistrationService.onboardTenant(request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("instead of requested tenant 'acme-corp'");
    }

    @Test
    void shouldResumeOnboardingWhenKeycloakUserAlreadyExistsInSameTenant() {
        TenantOnboardingRequest request = new TenantOnboardingRequest(
                "acme-corp",
                TEST_USERNAME,
                TEST_EMAIL,
                "Test",
                "User",
                TEST_PASSWORD,
                9848022334L,
                "junitAddress",
                null,
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                BigDecimal.valueOf(25_000));

        when(registrationService.registerUserAndReturnId(any(RegistrationRequest.class), eq("acme-corp")))
                .thenThrow(new UserAlreadyExistsException("Username or email is already taken."));
        when(registrationService.searchUsers(TEST_USERNAME))
                .thenReturn(List.of(new UserSummary(TEST_USERNAME, TEST_EMAIL, "Test", "User", "acme-corp")));
        when(customerServiceClient.createTenantCustomer(any(CustomerRequest.class)))
                .thenReturn(new CustomerResponse(
                        99L,
                        TEST_USERNAME,
                        TEST_EMAIL,
                        "9848022334",
                        "junitAddress",
                        null,
                        "Test City",
                        "Test State",
                        "12345",
                        "Test Country",
                        BigDecimal.valueOf(25_000),
                        "acme-corp"));

        CustomerResponse response = userRegistrationService.onboardTenant(request);

        assertThat(response.customerId()).isEqualTo(99L);
        assertThat(response.tenantId()).isEqualTo("acme-corp");
    }

    private static Stream<RuntimeException> indeterminateCustomerFailures() {
        return Stream.of(
                new ResourceAccessException("Response timed out", new SocketTimeoutException("Read timed out")),
                new HttpClientErrorException(HttpStatus.REQUEST_TIMEOUT),
                new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR),
                new HttpServerErrorException(HttpStatus.BAD_GATEWAY),
                new HttpServerErrorException(HttpStatus.GATEWAY_TIMEOUT),
                new RestClientException("Cannot decode customer response"));
    }
}
