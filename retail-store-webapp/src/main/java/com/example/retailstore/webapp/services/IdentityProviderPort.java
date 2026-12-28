package com.example.retailstore.webapp.services;

import com.example.retailstore.webapp.model.request.RegistrationRequest;
import com.example.retailstore.webapp.model.response.UserSummary;
import java.util.List;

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
     * Registers a user under the specified tenant and returns the immutable identity provider user
     * ID when available.
     *
     * @param request profile and credentials for the new user account
     * @param tenantId the tenant identifier to assign to the user's {@code tenant_id} attribute
     * @return the created user ID, or {@code null} if the implementation does not return one
     */
    default String registerUserAndReturnId(RegistrationRequest request, String tenantId) {
        registerUser(request, tenantId);
        return null;
    }

    /**
     * Deletes a user account by its immutable identity provider ID.
     *
     * @param userId the identity provider user ID to remove
     */
    default void deleteUserById(String userId) {
        throw new UnsupportedOperationException("deleteUserById is not implemented");
    }

    /**
     * Updates the {@code tenant_id} attribute of an existing user in the identity provider.
     *
     * @param username the username to update
     * @param tenantId the new tenant identifier
     */
    default void updateUserTenant(String username, String tenantId) {
        throw new UnsupportedOperationException("updateUserTenant is not implemented");
    }

    /**
     * Searches users in the identity provider matching the query string.
     *
     * @param query search term (username, email, first or last name)
     * @return matching user summaries
     */
    default List<UserSummary> searchUsers(String query) {
        return List.of();
    }

    /**
     * Searches users in the identity provider with pagination offset and limit.
     */
    default List<UserSummary> searchUsers(String query, int first, int max) {
        return searchUsers(query);
    }

    /**
     * Checks whether any user in the identity provider is already assigned to the given tenant ID.
     */
    default boolean isTenantRegistered(String tenantId) {
        return searchUsers("", 0, 100).stream()
                .map(UserSummary::tenantId)
                .anyMatch(existing -> existing != null && existing.equalsIgnoreCase(tenantId));
    }

    /**
     * Deletes a user account matching the username.
     *
     * @param username the username to remove from the identity provider
     */
    void deleteUserByUsername(String username);
}
