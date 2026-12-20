package com.example.retailstore.webapp.web.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;

import com.example.retailstore.webapp.clients.customer.CustomerResponse;
import com.example.retailstore.webapp.common.AbstractIntegrationTest;
import com.example.retailstore.webapp.model.request.BulkTenantReassignmentRequest;
import com.example.retailstore.webapp.model.request.TenantOnboardingRequest;
import com.example.retailstore.webapp.model.request.TenantReassignmentRequest;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class TenantOnboardingControllerIT extends AbstractIntegrationTest {

    private static final String REALM_NAME = "retailstore";
    private static final String TENANT_ID = "acme-corp";
    private static final String USERNAME = "acmeadmin";
    private static final String CUSTOMER_SERVICE_API_PATH = "/payment-service/api/customers";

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
    void shouldOnboardTenantAndCreateKeycloakUserWithTenantAttribute() {
        TenantOnboardingRequest request = new TenantOnboardingRequest(
                TENANT_ID,
                USERNAME,
                "acmeadmin@example.com",
                "Acme",
                "Admin",
                "Acme@1234",
                1234567890L,
                "123 Acme Way",
                "Suite 100",
                "Austin",
                "TX",
                "78701",
                "USA",
                BigDecimal.valueOf(25_000));

        CustomerResponse customerResponse = new CustomerResponse(
                42L,
                USERNAME,
                "acmeadmin@example.com",
                "1234567890",
                "123 Acme Way",
                "Suite 100",
                "Austin",
                "TX",
                "78701",
                "USA",
                BigDecimal.valueOf(25_000));

        gatewayServiceMock.stubFor(post(urlEqualTo(CUSTOMER_SERVICE_API_PATH))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.CREATED.value())
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody(jsonMapper.writeValueAsString(customerResponse))));

        mockMvcTester
                .post()
                .uri("/api/admin/tenants")
                .with(csrf())
                .with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                        .idToken(token -> token.claim("tenant_id", "default")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request))
                .assertThat()
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.tenantId").isEqualTo(TENANT_ID);
                    assertThat(json).extractingPath("$.username").isEqualTo(USERNAME);
                    assertThat(json).extractingPath("$.customerId").isEqualTo(42);
                });

        // Verify payment-service received X-Tenant-Id for the new tenant
        gatewayServiceMock.verify(
                postRequestedFor(urlEqualTo(CUSTOMER_SERVICE_API_PATH)).withHeader("X-Tenant-Id", equalTo(TENANT_ID)));

        // Verify Keycloak user was created with the tenant_id attribute
        Keycloak adminClient = keycloakContainer.getKeycloakAdminClient();
        List<UserRepresentation> users = adminClient.realm(REALM_NAME).users().searchByUsername(USERNAME, true);
        assertThat(users).hasSize(1);
        assertThat(users.getFirst().getAttributes()).containsKey("tenant_id");
        assertThat(users.getFirst().getAttributes().get("tenant_id")).containsExactly(TENANT_ID);
    }

    @Test
    void shouldForbidNonAdminFromOnboardingTenant() {
        TenantOnboardingRequest request = new TenantOnboardingRequest(
                TENANT_ID,
                USERNAME,
                "acmeadmin@example.com",
                "Acme",
                "Admin",
                "Acme@1234",
                1234567890L,
                "123 Acme Way",
                null,
                "Austin",
                "TX",
                "78701",
                "USA",
                BigDecimal.valueOf(10_000));

        mockMvcTester
                .post()
                .uri("/api/admin/tenants")
                .with(csrf())
                .with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_USER"))
                        .idToken(token -> token.claim("tenant_id", "default")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request))
                .assertThat()
                .hasStatus(HttpStatus.FORBIDDEN);

        mockMvcTester
                .get()
                .uri("/admin/tenants")
                .with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_USER"))
                        .idToken(token -> token.claim("tenant_id", "default")))
                .assertThat()
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldServeAdminTenantsPageForAdmin() {
        mockMvcTester
                .get()
                .uri("/admin/tenants")
                .with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                        .idToken(token -> token.claim("tenant_id", "default")))
                .assertThat()
                .hasStatus(HttpStatus.OK);
    }

    @Test
    void shouldReturnNotFoundWhenReassigningNonExistentUser() {
        mockMvcTester
                .put()
                .uri("/api/admin/tenants/users/missing-user")
                .with(csrf())
                .with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                        .idToken(token -> token.claim("tenant_id", "default")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(new TenantReassignmentRequest("new-tenant")))
                .assertThat()
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldSearchUsersAndBulkReassignTenantsForAdmin() {
        TenantOnboardingRequest onboardRequest = new TenantOnboardingRequest(
                TENANT_ID,
                USERNAME,
                "acmeadmin@example.com",
                "Acme",
                "Admin",
                "Acme@1234",
                1234567890L,
                "123 Acme Way",
                "Suite 100",
                "Austin",
                "TX",
                "78701",
                "USA",
                BigDecimal.valueOf(25_000));

        CustomerResponse customerResponse = new CustomerResponse(
                42L,
                USERNAME,
                "acmeadmin@example.com",
                "1234567890",
                "123 Acme Way",
                "Suite 100",
                "Austin",
                "TX",
                "78701",
                "USA",
                BigDecimal.valueOf(25_000));

        gatewayServiceMock.stubFor(post(urlEqualTo(CUSTOMER_SERVICE_API_PATH))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.CREATED.value())
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody(jsonMapper.writeValueAsString(customerResponse))));

        mockMvcTester
                .post()
                .uri("/api/admin/tenants")
                .with(csrf())
                .with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                        .idToken(token -> token.claim("tenant_id", "default")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(onboardRequest))
                .assertThat()
                .hasStatus(HttpStatus.CREATED);

        mockMvcTester
                .get()
                .uri("/api/admin/tenants/users?query=" + USERNAME)
                .with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                        .idToken(token -> token.claim("tenant_id", "default")))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$[0].username").isEqualTo(USERNAME);
                    assertThat(json).extractingPath("$[0].tenantId").isEqualTo(TENANT_ID);
                });

        mockMvcTester
                .put()
                .uri("/api/admin/tenants/users")
                .with(csrf())
                .with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                        .idToken(token -> token.claim("tenant_id", "default")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(
                        new BulkTenantReassignmentRequest(List.of(USERNAME), "reassigned-tenant")))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.tenantId").isEqualTo("reassigned-tenant");
                    assertThat(json).extractingPath("$.updatedCount").isEqualTo(1);
                });

        Keycloak adminClient = keycloakContainer.getKeycloakAdminClient();
        List<UserRepresentation> users = adminClient.realm(REALM_NAME).users().searchByUsername(USERNAME, true);
        assertThat(users).hasSize(1);
        assertThat(users.getFirst().getAttributes().get("tenant_id")).containsExactly("reassigned-tenant");
    }

    @Test
    void shouldForbidNonAdminFromSearchingOrBulkReassigningUsers() {
        mockMvcTester
                .get()
                .uri("/api/admin/tenants/users?query=acme")
                .with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_USER"))
                        .idToken(token -> token.claim("tenant_id", "default")))
                .assertThat()
                .hasStatus(HttpStatus.FORBIDDEN);

        mockMvcTester
                .put()
                .uri("/api/admin/tenants/users")
                .with(csrf())
                .with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_USER"))
                        .idToken(token -> token.claim("tenant_id", "default")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(
                        new BulkTenantReassignmentRequest(List.of(USERNAME), "reassigned-tenant")))
                .assertThat()
                .hasStatus(HttpStatus.FORBIDDEN);
    }
}
