package com.example.retailstore.webapp.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;

import com.example.retailstore.webapp.common.AbstractIntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class KeycloakTenantAvailabilityIT extends AbstractIntegrationTest {

    private static final String REALM_NAME = "retailstore";
    private static final String USERNAME = "tenantavailuser";
    private static final String REGISTERED_TENANT = "acme-it";

    @AfterEach
    void cleanupUsers() {
        Keycloak adminClient = keycloakContainer.getKeycloakAdminClient();
        List<UserRepresentation> users = adminClient.realm(REALM_NAME).users().searchByUsername(USERNAME, true);
        if (users != null) {
            for (UserRepresentation user : users) {
                adminClient.realm(REALM_NAME).users().get(user.getId()).remove();
            }
        }
    }

    @Test
    void checkTenantAvailability_queriesKeycloakByTenantIdAttribute() {
        Keycloak adminClient = keycloakContainer.getKeycloakAdminClient();
        UserRepresentation user = new UserRepresentation();
        user.setUsername(USERNAME);
        user.setEmail(USERNAME + "@example.com");
        user.setFirstName("Tenant");
        user.setLastName("Avail");
        user.setEnabled(true);
        user.setAttributes(Map.of("tenant_id", List.of(REGISTERED_TENANT)));
        try (var createResp = adminClient.realm(REALM_NAME).users().create(user)) {
            assertThat(createResp.getStatus()).isEqualTo(HttpStatus.CREATED.value());
        }

        assertThat(mockMvcTester
                        .get()
                        .uri("/api/admin/tenants/availability")
                        .param("tenantId", REGISTERED_TENANT)
                        .with(oidcLogin()
                                .idToken(token -> token.claim("tenant_id", "default"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .accept(MediaType.APPLICATION_JSON))
                .hasStatus(HttpStatus.OK)
                .bodyJson()
                .extractingPath("$.available")
                .isEqualTo(false);

        assertThat(mockMvcTester
                        .get()
                        .uri("/api/admin/tenants/availability")
                        .param("tenantId", "unused-it")
                        .with(oidcLogin()
                                .idToken(token -> token.claim("tenant_id", "default"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .accept(MediaType.APPLICATION_JSON))
                .hasStatus(HttpStatus.OK)
                .bodyJson()
                .extractingPath("$.available")
                .isEqualTo(true);

        assertThat(mockMvcTester
                        .get()
                        .uri("/api/admin/tenants/availability")
                        .param("tenantId", "default")
                        .with(oidcLogin()
                                .idToken(token -> token.claim("tenant_id", "default"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .accept(MediaType.APPLICATION_JSON))
                .hasStatus(HttpStatus.OK)
                .bodyJson()
                .extractingPath("$.available")
                .isEqualTo(false);
    }
}
