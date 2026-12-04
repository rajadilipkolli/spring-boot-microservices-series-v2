package com.example.e2e;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.notNullValue;

import com.example.e2e.auth.KeycloakAuthClient;
import com.example.e2e.config.E2EConfig;
import io.restassured.path.json.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("e2e")
@DisplayName("E2E - Keycloak Authentication & OAuth2 Validation")
class KeycloakSecurityE2ETest {

    @BeforeAll
    static void setup() {
        E2EConfig.initRestAssured();
    }

    @Test
    @DisplayName("Should successfully authenticate with Keycloak and acquire access token via ROPC")
    void shouldAcquireKeycloakAccessToken() {
        String token = KeycloakAuthClient.getAccessToken();
        assertThat(token).as("Keycloak OAuth2 token should not be null").isNotBlank();

        String[] parts = token.split("\\.");
        assertThat(parts).as("Access token should be a 3-part JWT").hasSize(3);

        String payloadJson =
                new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        JsonPath claims = JsonPath.from(payloadJson);

        assertThat(claims.getString("preferred_username")).isEqualTo("retail");
        assertThat(claims.getString("tenant_id"))
                .as("Keycloak access token must include non-blank tenant_id claim")
                .isEqualTo("retail");
        List<String> clientRoles = claims.getList("resource_access.retailstore-webapp.roles");
        assertThat(clientRoles).contains("ADMIN");
    }

    @Test
    @DisplayName("Should successfully acquire client credentials token for retailstore-webapp")
    void shouldAcquireClientCredentialsToken() {
        String token = KeycloakAuthClient.getClientCredentialsToken();
        assertThat(token).as("Client credentials token should not be null").isNotBlank();
    }

    @Test
    @DisplayName("Should query OpenID configuration from Keycloak realm")
    void shouldExposeOpenIdConfiguration() {
        String keycloakUrl = E2EConfig.getKeycloakUrl();
        given().when()
                .get(keycloakUrl + "/realms/retailstore/.well-known/openid-configuration")
                .then()
                .statusCode(200)
                .body("issuer", notNullValue())
                .body("token_endpoint", notNullValue());
    }
}
