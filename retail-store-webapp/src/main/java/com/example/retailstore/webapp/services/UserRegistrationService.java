package com.example.retailstore.webapp.services;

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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserRegistrationService {

    private final String registrationTenant;

    private static final Logger log = LoggerFactory.getLogger(UserRegistrationService.class);

    private final IdentityProviderPort identityProviderPort;
    private final CustomerServiceClient customerServiceClient;

    public UserRegistrationService(
            IdentityProviderPort identityProviderPort,
            CustomerServiceClient customerServiceClient,
            @Value("${app.multitenancy.default-tenant:default}") String registrationTenant) {
        this.registrationTenant = registrationTenant;
        this.identityProviderPort = identityProviderPort;
        this.customerServiceClient = customerServiceClient;
    }

    /**
     * Registers a user with the identity provider, then gets or creates the payment customer using
     * the supplied address components and an initial available balance of 10,000. Identity provider
     * and customer-service failures propagate, including duplicate-user errors. A customer
     * validation failure (HTTP 400), authentication rejection (HTTP 401), or duplicate rejection
     * (HTTP 409) triggers an attempt to delete the user by username; the customer error is rethrown
     * if deletion returns normally. A deletion failure propagates instead. Other customer-service
     * failures do not trigger deletion because customer creation may have completed.
     *
     * @param request validated user and customer registration details
     * @return the customer response after both service calls complete
     */
    public CustomerResponse registerUserAndCustomer(RegistrationRequest request) {
        return registerUserAndCustomer(
                request, registrationTenant, BigDecimal.valueOf(10_000), customerServiceClient::getOrCreateCustomer);
    }

    /**
     * Onboards a new tenant by creating its initial Keycloak user with the {@code tenant_id}
     * attribute and its corresponding customer record in {@code payment-service} under that tenant.
     */
    public CustomerResponse onboardTenant(TenantOnboardingRequest request) {
        RegistrationRequest registration = new RegistrationRequest(
                request.username(),
                request.email(),
                request.firstName(),
                request.lastName(),
                request.password(),
                request.phone(),
                request.addressLine1(),
                request.addressLine2(),
                request.city(),
                request.state(),
                request.zipCode(),
                request.country());
        BigDecimal balance = request.initialBalance() != null ? request.initialBalance() : BigDecimal.valueOf(10_000);
        try {
            return registerUserAndCustomer(
                    registration, request.tenantId(), balance, customerServiceClient::createTenantCustomer);
        } catch (UserAlreadyExistsException ex) {
            // Resumable onboarding: if a previous attempt created the Keycloak user in this exact
            // tenant and then failed with an ambiguous payment error (timeout/5xx), resume customer
            // creation instead of permanently blocking retries.
            boolean sameTenantUserExists = identityProviderPort.searchUsers(request.username()).stream()
                    .anyMatch(user -> request.username().equals(user.username())
                            && request.tenantId().equals(user.tenantId()));
            if (!sameTenantUserExists) {
                throw ex;
            }
            log.info(
                    "Keycloak user '{}' already exists in tenant '{}'; resuming customer onboarding",
                    request.username(),
                    request.tenantId());
            CustomerRequest customerRequest = buildCustomerRequest(registration, balance);
            CustomerResponse customerResponse = TenantContext.callWithTenant(
                    request.tenantId(), () -> customerServiceClient.createTenantCustomer(customerRequest));
            verifyCustomerTenant(customerResponse, request.tenantId(), request.username());
            return customerResponse;
        }
    }

    /**
     * Reassigns an existing Keycloak user's {@code tenant_id} attribute to {@code tenantId}.
     * The user must re-login to receive a fresh token with the updated tenant claim.
     */
    public void reassignUserTenant(String username, String tenantId) {
        log.info("Reassigning user {} to tenant {}", username, tenantId);
        identityProviderPort.updateUserTenant(username, tenantId);
    }

    /**
     * Reassigns multiple Keycloak users' {@code tenant_id} attribute to {@code tenantId} and
     * returns per-user outcomes so partial failures are visible to the administrator.
     */
    public BulkReassignmentResult reassignUsersTenant(List<String> usernames, String tenantId) {
        log.info("Reassigning {} user(s) to tenant {}", usernames.size(), tenantId);
        List<String> updated = new ArrayList<>();
        Map<String, String> failed = new LinkedHashMap<>();
        for (String username : usernames) {
            try {
                identityProviderPort.updateUserTenant(username, tenantId);
                updated.add(username);
            } catch (Exception ex) {
                log.warn("Failed to reassign user '{}' to tenant '{}': {}", username, tenantId, ex.getMessage());
                failed.put(
                        username,
                        ex.getMessage() != null
                                ? ex.getMessage()
                                : ex.getClass().getSimpleName());
            }
        }
        return new BulkReassignmentResult(updated, failed);
    }

    public record BulkReassignmentResult(List<String> updated, Map<String, String> failed) {}

    /**
     * Searches users in the identity provider matching {@code query}.
     */
    public List<UserSummary> searchUsers(String query) {
        return identityProviderPort.searchUsers(query);
    }

    /**
     * Searches users in the identity provider matching {@code query} with page-based pagination.
     */
    public List<UserSummary> searchUsers(String query, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        long offset = (long) safePage * safeSize;
        if (offset > Integer.MAX_VALUE) {
            throw new InvalidRequestException("Requested user search offset is too large.");
        }
        return identityProviderPort.searchUsers(query, (int) offset, safeSize);
    }

    /**
     * Checks whether the given tenant ID is already registered in the identity provider.
     */
    public boolean isTenantRegistered(String tenantId) {
        return "default".equalsIgnoreCase(tenantId) || identityProviderPort.isTenantRegistered(tenantId);
    }

    private CustomerResponse registerUserAndCustomer(
            RegistrationRequest request,
            String tenantId,
            BigDecimal initialBalance,
            Function<CustomerRequest, CustomerResponse> customerCreator) {
        log.info("Received registration request for user: {} in tenant: {}", request.username(), tenantId);
        String createdUserId = identityProviderPort.registerUserAndReturnId(request, tenantId);
        try {
            CustomerRequest customerRequest = buildCustomerRequest(request, initialBalance);
            CustomerResponse customerResponse =
                    TenantContext.callWithTenant(tenantId, () -> customerCreator.apply(customerRequest));
            verifyCustomerTenant(customerResponse, tenantId, request.username());

            log.info(
                    "User {} registered successfully in tenant {} with id: {}",
                    request.username(),
                    tenantId,
                    customerResponse.customerId());
            return customerResponse;
        } catch (HttpClientErrorException ex) {
            // These statuses are explicit rejections in the customer creation API contract.
            int status = ex.getStatusCode().value();
            if (status == 400 || status == 401 || status == 409) {
                log.error(
                        "Customer creation rejected for user {} in tenant {}; compensating Keycloak user",
                        request.username(),
                        tenantId,
                        ex);
                if (createdUserId != null) {
                    identityProviderPort.deleteUserById(createdUserId);
                } else {
                    identityProviderPort.deleteUserByUsername(request.username());
                }
            }
            throw ex;
        }
    }

    private static CustomerRequest buildCustomerRequest(RegistrationRequest request, BigDecimal initialBalance) {
        return new CustomerRequest(
                request.username(),
                request.email(),
                String.valueOf(request.phone()),
                request.addressLine1(),
                request.addressLine2(),
                request.city(),
                request.state(),
                request.zipCode(),
                request.country(),
                initialBalance);
    }

    // Do not trust echoed headers blindly: in JWT mode api-gateway enforces the caller token's
    // tenant_id claim. Fail loudly if payment-service wrote the customer under a different tenant
    // than the Keycloak user so onboarding never reports a silent cross-tenant mismatch.
    private static void verifyCustomerTenant(
            CustomerResponse customerResponse, String expectedTenantId, String username) {
        if (customerResponse.tenantId() != null && !expectedTenantId.equals(customerResponse.tenantId())) {
            log.error(
                    "Tenant mismatch during onboarding for user '{}': Keycloak tenant='{}' but payment-service wrote tenant='{}'",
                    username,
                    expectedTenantId,
                    customerResponse.tenantId());
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Customer was created under tenant '"
                            + customerResponse.tenantId()
                            + "' instead of requested tenant '"
                            + expectedTenantId
                            + "'.");
        }
    }
}
