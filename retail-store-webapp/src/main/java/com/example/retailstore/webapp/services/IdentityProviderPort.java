package com.example.retailstore.webapp.services;

import com.example.retailstore.webapp.model.request.RegistrationRequest;

/**
 * Port interface for identity provider operations such as user registration and deletion.
 */
public interface IdentityProviderPort {

    /**
     * Registers a user with the identity provider using the default registration tenant.
     *
     * @param request profile and credentials for the new user account
     */
    void registerUser(RegistrationRequest request);

    /**
     * Registers a user with the identity provider under the specified tenant.
     *
     * @param request profile and credentials for the new user account
     * @param tenantId the tenant identifier to assign to the user's {@code tenant_id} attribute
     */
    default void registerUser(RegistrationRequest request, String tenantId) {
        registerUser(request);
    }

    /**
     * Deletes a user account matching the username.
     *
     * @param username the username to remove from the identity provider
     */
    void deleteUserByUsername(String username);
}
