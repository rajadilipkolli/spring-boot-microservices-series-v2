package config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

/** Supplies a shared tenant-scoped token without adding requests to the load metrics. */
public final class KeycloakAccessToken {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    private final HttpClient httpClient =
            HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT).build();
    private final URI tokenEndpoint =
            URI.create(
                    envOrDefault("KEYCLOAK_URL", "http://localhost:9191").replaceAll("/+$", "")
                            + "/realms/retailstore/protocol/openid-connect/token");
    private final String username;
    private final String passwordEnv;
    private final String defaultPassword;
    private String authorizationHeader;
    private Instant refreshAt = Instant.MIN;

    public KeycloakAccessToken() {
        this("raja", "RAJA_PASSWORD", "demo-throwaway-raja-pass");
    }

    public KeycloakAccessToken(String username, String passwordEnv, String defaultPassword) {
        this.username = username;
        this.passwordEnv = passwordEnv;
        this.defaultPassword = defaultPassword;
    }

    public String username() {
        return username;
    }

    public synchronized String authorizationHeader() {
        Instant requestedAt = Instant.now();
        if (requestedAt.isBefore(refreshAt)) {
            return authorizationHeader;
        }

        String secret = envOrDefault("OAUTH2_CLIENT_SECRET", "demo-throwaway-oauth-secret");
        // The seeded user carries the tenant_id claim required by the gateway.
        String password = envOrDefault(passwordEnv, defaultPassword);
        HttpRequest request =
                HttpRequest.newBuilder(tokenEndpoint)
                        .timeout(REQUEST_TIMEOUT)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(
                                HttpRequest.BodyPublishers.ofString(
                                        "grant_type=password&client_id=retailstore-webapp&username="
                                                + URLEncoder.encode(
                                                        username, StandardCharsets.UTF_8)
                                                + "&client_secret="
                                                + URLEncoder.encode(secret, StandardCharsets.UTF_8)
                                                + "&password="
                                                + URLEncoder.encode(
                                                        password, StandardCharsets.UTF_8)))
                        .build();
        try {
            var response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException(
                        "Keycloak test user token request returned HTTP " + response.statusCode());
            }
            JsonNode body = JSON.readTree(response.body());
            String token = body.path("access_token").asText("");
            long expiresIn = body.path("expires_in").asLong();
            if (token.isBlank() || expiresIn <= 0) {
                throw new IllegalStateException(
                        "Keycloak response is missing a valid access token or expiry");
            }
            authorizationHeader = "Bearer " + token;
            refreshAt = requestedAt.plusSeconds(expiresIn - Math.min(30, expiresIn / 2));
            return authorizationHeader;
        } catch (IOException e) {
            // Parse and transport errors can contain request or response content.
            throw new IllegalStateException("Could not read the Keycloak token response");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while requesting a Keycloak access token");
        }
    }

    private static String envOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isEmpty() ? fallback : value;
    }
}
