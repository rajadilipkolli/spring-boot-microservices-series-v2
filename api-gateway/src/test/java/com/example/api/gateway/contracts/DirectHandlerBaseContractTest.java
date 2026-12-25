/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.api.gateway.contracts;

import com.example.api.gateway.config.ContainerConfig;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Separate verifier base for direct {@code api-gateway} handlers (generate, fallback, root
 * redirect) that do not require forwarded downstream provider stubs.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.cloud.discovery.reactive.enabled=false",
            "spring.cloud.gateway.server.webflux.discovery.locator.enabled=false"
        })
@ActiveProfiles("test")
@Import(ContainerConfig.class)
public abstract class DirectHandlerBaseContractTest {

    @LocalServerPort private int port;

    @BeforeEach
    void setupContractTest() {
        RestAssured.baseURI = "http://localhost:" + port;
    }

    @AfterEach
    void resetContractClient() {
        RestAssured.reset();
    }
}
