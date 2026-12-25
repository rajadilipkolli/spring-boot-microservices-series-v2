/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.contracts;

import com.example.paymentservice.common.AbstractIntegrationTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Base test class for Spring Cloud Contract verification in {@code payment-service}. */
public abstract class BaseContractTest extends AbstractIntegrationTest {

    @LocalServerPort private int port;

    @Value("${server.servlet.context-path:}")
    private String basePath;

    @BeforeEach
    void setupContractTest() {
        RestAssured.baseURI = "http://localhost:" + port;
        RestAssured.basePath = basePath;
    }

    @AfterEach
    void resetContractClient() {
        RestAssured.reset();
    }
}
