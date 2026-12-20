package com.example.retailstore.webapp.services;

import com.example.retailstore.webapp.config.KeycloakProperties;
import com.example.retailstore.webapp.exception.KeyCloakException;
import com.example.retailstore.webapp.exception.UserAlreadyExistsException;
import com.example.retailstore.webapp.model.request.RegistrationRequest;
import com.example.retailstore.webapp.model.response.UserSummary;
import jakarta.ws.rs.core.Response;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class KeycloakRegistrationService implements IdentityProviderPort {

    private final String registrationTenant;

    private static final Logger log = LoggerFactory.getLogger(KeycloakRegistrationService.class);

    private final Keycloak keycloakClient;
    private final String realm;

    /**
     * Creates a registration service using an existing admin client.
     *
     * @param keycloakProperties configuration containing the target registration realm
     * @param keycloakClient client used to create users and assign realm roles
     */
    KeycloakRegistrationService(
            KeycloakProperties keycloakProperties,
            Keycloak keycloakClient,
            @Value("${app.multitenancy.default-tenant:default}") String registrationTenant) {
        this.registrationTenant = registrationTenant;
        this.realm = keycloakProperties.getRealm();
        this.keycloakClient = keycloakClient;
    }

    /**
     * Creates an enabled account and then assigns the realm's {@code user} role.
     *
     * <p>Role assignment occurs after account creation; a role assignment failure leaves the account
     * in Keycloak. The user creation response is closed on success or failure.
     *
     * @param request profile and password for the new account
     * @throws UserAlreadyExistsException if user creation returns HTTP 409
     * @throws KeyCloakException if user creation returns another status of 400 or higher
     */
    @Override
    public void registerUser(RegistrationRequest request) {
        registerUser(request, registrationTenant);
    }

    @Override
    public void registerUser(RegistrationRequest request, String tenantId) {
        registerUserAndReturnId(request, tenantId);
    }

    @Override
    public String registerUserAndReturnId(RegistrationRequest request, String tenantId) {
        UserRepresentation user = getUserRepresentation(request, tenantId);

        RealmResource realmResource = keycloakClient.realm(realm);
        try (Response response = realmResource.users().create(user)) {
            if (response.getStatus() == 409) {
                throw new UserAlreadyExistsException("Username or email is already taken.");
            } else if (response.getStatus() >= 400) {
                throw new KeyCloakException("Failed to register user. Status: " + response.getStatus());
            }
            String userId = CreatedResponseUtil.getCreatedId(response);
            try {
                realmResource
                        .users()
                        .get(userId)
                        .roles()
                        .realmLevel()
                        .add(List.of(realmResource.roles().get("user").toRepresentation()));
            } catch (Exception e) {
                try {
                    realmResource.users().get(userId).remove();
                } catch (Exception cleanupException) {
                    e.addSuppressed(cleanupException);
                }
                throw e;
            }
            return userId;
        }
    }

    @Override
    public void updateUserTenant(String username, String tenantId) {
        RealmResource realmResource = keycloakClient.realm(realm);
        List<UserRepresentation> users = realmResource.users().searchByUsername(username, true);
        if (users == null || users.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found: " + username);
        }
        UserRepresentation user = users.getFirst();
        Map<String, List<String>> attributes =
                user.getAttributes() != null ? new HashMap<>(user.getAttributes()) : new HashMap<>();
        attributes.put("tenant_id", List.of(tenantId));
        user.setAttributes(attributes);
        realmResource.users().get(user.getId()).update(user);
    }

    @Override
    public List<UserSummary> searchUsers(String query) {
        RealmResource realmResource = keycloakClient.realm(realm);
        List<UserRepresentation> users = realmResource.users().search(query, 0, 50);
        if (users == null) {
            return List.of();
        }
        return users.stream()
                .map(u -> {
                    String tenantId = "";
                    if (u.getAttributes() != null
                            && u.getAttributes().get("tenant_id") != null
                            && !u.getAttributes().get("tenant_id").isEmpty()) {
                        tenantId = u.getAttributes().get("tenant_id").getFirst();
                    }
                    return new UserSummary(u.getUsername(), u.getEmail(), u.getFirstName(), u.getLastName(), tenantId);
                })
                .toList();
    }

    @Override
    public void deleteUserById(String userId) {
        try {
            keycloakClient.realm(realm).users().get(userId).remove();
        } catch (Exception cleanupException) {
            log.error("Failed to delete Keycloak user by id during registration compensation", cleanupException);
        }
    }

    @Override
    public void updateUserTenant(String username, String tenantId) {
        RealmResource realmResource = keycloakClient.realm(realm);
        List<UserRepresentation> users = realmResource.users().searchByUsername(username, true);
        if (users == null || users.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found: " + username);
        }
        UserRepresentation user = users.getFirst();
        Map<String, List<String>> attributes =
                user.getAttributes() != null ? new HashMap<>(user.getAttributes()) : new HashMap<>();
        attributes.put("tenant_id", List.of(tenantId));
        user.setAttributes(attributes);
        realmResource.users().get(user.getId()).update(user);
    }

    @Override
    public List<UserSummary> searchUsers(String query) {
        RealmResource realmResource = keycloakClient.realm(realm);
        List<UserRepresentation> users = realmResource.users().search(query, 0, 50);
        if (users == null) {
            return List.of();
        }
        return users.stream()
                .map(u -> {
                    String tenantId = "";
                    if (u.getAttributes() != null
                            && u.getAttributes().get("tenant_id") != null
                            && !u.getAttributes().get("tenant_id").isEmpty()) {
                        tenantId = u.getAttributes().get("tenant_id").getFirst();
                    }
                    return new UserSummary(u.getUsername(), u.getEmail(), u.getFirstName(), u.getLastName(), tenantId);
                })
                .toList();
    }

    /**
     * Deletes an account matching the username, logging and suppressing cleanup errors.
     *
     * @param username the username to remove from Keycloak
     */
    @Override
    public void deleteUserByUsername(String username) {
        try {
            RealmResource realmResource = keycloakClient.realm(realm);
            List<UserRepresentation> users = realmResource.users().searchByUsername(username, true);
            if (users != null) {
                for (UserRepresentation user : users) {
                    realmResource.users().get(user.getId()).remove();
                }
            }
        } catch (Exception cleanupException) {
            log.error("Failed to delete Keycloak user during registration compensation", cleanupException);
        }
    }

    /**
     * Maps registration details to an enabled Keycloak user with a non-temporary password.
     *
     * @param request profile and password for the new account
     * @return user representation ready for creation
     */
    private UserRepresentation getUserRepresentation(RegistrationRequest request, String tenantId) {
        UserRepresentation user = new UserRepresentation();
        user.setUsername(request.username());
        user.setEmail(request.email());
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setEnabled(true);

        CredentialRepresentation credential = new CredentialRepresentation();
        credential.setType(CredentialRepresentation.PASSWORD);
        credential.setValue(request.password());
        credential.setTemporary(false);
        user.setCredentials(List.of(credential));
        user.singleAttribute("tenant_id", tenantId);
        return user;
    }
}
