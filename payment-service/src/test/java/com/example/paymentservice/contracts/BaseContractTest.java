/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.contracts;

import com.example.paymentservice.common.AbstractIntegrationTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Base test class for Spring Cloud Contract verification in {@code payment-service}. */
public abstract class BaseContractTest extends AbstractIntegrationTest {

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
