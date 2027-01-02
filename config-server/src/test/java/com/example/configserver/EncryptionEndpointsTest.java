/* Licensed under Apache-2.0 2026 */
package com.example.configserver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.Filter;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "encrypt.key=config-server-test-key",
            "spring.security.user.name=test-user",
            "spring.security.user.password=test-password"
        })
class EncryptionEndpointsTest {

    @LocalServerPort private int port;

    @Test
    void authenticatedEncryptionPostsWorkWithoutCsrfTokens() {
        for (String suffix : new String[] {"", "/test-app/test-profile"}) {
            String ciphertext =
                    authenticatedPost("/encrypt" + suffix)
                            .body("sample-value")
                            .retrieve()
                            .body(String.class);
            assertThat(ciphertext).isNotBlank().isNotEqualTo("sample-value");

            String decrypted =
                    authenticatedPost("/decrypt" + suffix)
                            .body(ciphertext)
                            .retrieve()
                            .body(String.class);
            assertThat(decrypted).isEqualTo("sample-value");
        }
    }

    @Test
    void encryptionStillRequiresAuthenticationAndOtherPostsStillRequireCsrf(
            WebApplicationContext context) throws Exception {
        var unauthenticatedStatus =
                client().post()
                        .uri("/encrypt/test-app/test-profile")
                        .body("sample-value")
                        .exchange((request, response) -> response.getStatusCode());
        assertThat(unauthenticatedStatus).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Inspect the security filter response before the container redispatches to /error.
        MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build()
                .perform(post("/encrypt/not-an-encryption-endpoint"))
                .andExpect(status().isForbidden());
    }

    private RestClient.RequestBodySpec authenticatedPost(String path) {
        return client().post()
                .uri(path)
                .headers(
                        headers ->
                                headers.setBasicAuth(
                                        "test-user", "test-password", StandardCharsets.UTF_8));
    }

    private RestClient client() {
        return RestClient.create("http://localhost:" + port);
    }
}
