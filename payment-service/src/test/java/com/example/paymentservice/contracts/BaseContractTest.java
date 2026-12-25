/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.contracts;

import static org.mockito.BDDMockito.given;

import com.example.common.dto.PagedResult;
import com.example.paymentservice.common.AbstractIntegrationTest;
import io.restassured.RestAssured;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

/** Base test class for Spring Cloud Contract verification in {@code payment-service}. */
@Import(BaseContractTest.TestJwtDecoderConfig.class)
@Sql(
        scripts = "/contracts-fixtures/customer.sql",
        config = @SqlConfig(transactionMode = SqlConfig.TransactionMode.ISOLATED))
@Sql(
        statements = {
            "SET LOCAL app.current_tenant = 'default'",
            "DELETE FROM payment.customers WHERE tenant_id = 'default' AND id = 1"
        },
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD,
        config = @SqlConfig(transactionMode = SqlConfig.TransactionMode.ISOLATED))
public abstract class BaseContractTest extends AbstractIntegrationTest {

    @LocalServerPort private int port;

    @BeforeEach
    void setupContractTest() {
        given(orderServiceProxy.getOrdersByCustomerId(1L, 0, 10, "id,asc"))
                .willReturn(new PagedResult<>(List.of(), 0, 1, 0, true, true, false, false));
        RestAssured.baseURI = "http://localhost:" + port;
    }

    @AfterEach
    void resetContractClient() {
        RestAssured.reset();
    }

    /**
     * Deterministic test JWT decoder retaining the real {@code DltSecurityConfig} filter chain.
     * Supports {@code admin-token} (with {@code ADMIN} role) and {@code user-token} (non-admin).
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class TestJwtDecoderConfig {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return token -> {
                Instant now = Instant.now();
                Jwt.Builder builder =
                        Jwt.withTokenValue(token)
                                .header("alg", "none")
                                .issuedAt(now)
                                .expiresAt(now.plusSeconds(3600))
                                .subject("contract-test-user");
                if ("admin-token".equals(token)) {
                    builder.claim(
                            "resource_access",
                            Map.of("retailstore-webapp", Map.of("roles", List.of("ADMIN"))));
                } else {
                    builder.claim(
                            "resource_access",
                            Map.of("retailstore-webapp", Map.of("roles", List.of("USER"))));
                }
                return builder.build();
            };
        }
    }
}
