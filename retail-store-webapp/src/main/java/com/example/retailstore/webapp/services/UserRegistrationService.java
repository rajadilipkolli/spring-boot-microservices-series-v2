package com.example.retailstore.webapp.services;

import com.example.common.multitenancy.TenantContext;
import com.example.retailstore.webapp.clients.customer.CustomerRequest;
import com.example.retailstore.webapp.clients.customer.CustomerResponse;
import com.example.retailstore.webapp.clients.customer.CustomerServiceClient;
import com.example.retailstore.webapp.model.request.RegistrationRequest;
import com.example.retailstore.webapp.model.request.TenantOnboardingRequest;
import com.example.retailstore.webapp.model.response.UserSummary;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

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
        return registerUserAndCustomer(
                registration, request.tenantId(), balance, customerServiceClient::createTenantCustomer);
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
     * Reassigns multiple Keycloak users' {@code tenant_id} attribute to {@code tenantId}.
     */
    public void reassignUsersTenant(List<String> usernames, String tenantId) {
        log.info("Reassigning {} user(s) to tenant {}", usernames.size(), tenantId);
        for (String username : usernames) {
            identityProviderPort.updateUserTenant(username, tenantId);
        }
    }

    /**
     * Searches users in the identity provider matching {@code query}.
     */
    public List<UserSummary> searchUsers(String query) {
        return identityProviderPort.searchUsers(query);
    }

    private CustomerResponse registerUserAndCustomer(
            RegistrationRequest request,
            String tenantId,
            BigDecimal initialBalance,
            Function<CustomerRequest, CustomerResponse> customerCreator) {
        log.info("Received registration request for user: {} in tenant: {}", request.username(), tenantId);
        identityProviderPort.registerUser(request, tenantId);
        try {
            CustomerRequest customerRequest = new CustomerRequest(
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
            CustomerResponse customerResponse =
                    TenantContext.callWithTenant(tenantId, () -> customerCreator.apply(customerRequest));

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
                identityProviderPort.deleteUserByUsername(request.username());
            }
            throw ex;
        }
    }
}
