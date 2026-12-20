package com.example.retailstore.webapp.clients.customer;

import org.springframework.security.oauth2.client.annotation.ClientRegistrationId;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

@HttpExchange("/payment-service")
public interface CustomerServiceClient {

    @ClientRegistrationId("retailstore-webapp-client")
    @PostExchange("/api/customers")
    CustomerResponse getOrCreateCustomer(@RequestBody CustomerRequest customer);

    /**
     * Creates a tenant customer using the authenticated admin's {@code retailstore-webapp} OAuth2
     * registration.
     */
    @ClientRegistrationId("retailstore-webapp")
    @PostExchange("/api/customers")
    CustomerResponse createTenantCustomer(@RequestBody CustomerRequest customer);

    /**
     * Retrieves a customer by name using the {@code retailstore-webapp} OAuth2 registration.
     * Authorization and downstream request failures, including a missing customer, propagate to
     * the caller.
     *
     * @param name customer name to look up
     * @return the customer returned by the payment service
     */
    @ClientRegistrationId("retailstore-webapp")
    @GetExchange("/api/customers/name/{name}")
    CustomerResponse getCustomerByName(@PathVariable String name);

    /**
     * Retrieves a customer by email using the {@code retailstore-webapp} OAuth2 registration.
     * Authorization and downstream request failures, including a missing customer, propagate to
     * the caller.
     *
     * @param email customer email address to look up
     * @return the customer returned by the payment service
     */
    @ClientRegistrationId("retailstore-webapp")
    @GetExchange("/api/customers/by-email")
    CustomerResponse getCustomerByEmail(@RequestParam("email") String email);
}
