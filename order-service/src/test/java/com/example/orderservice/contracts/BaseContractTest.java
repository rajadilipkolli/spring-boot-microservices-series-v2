/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.contracts;

import com.example.orderservice.common.AbstractIntegrationTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Base test class for Spring Cloud Contract verification in {@code order-service}. */
public abstract class BaseContractTest extends AbstractIntegrationTest {

    @LocalServerPort private int port;

    @BeforeEach
    void setupContractTest() {
        mockProductsExistsRequest(true, "P001");
        RestAssured.port = port;
    }

    @AfterEach
    void resetContractClient() {
        RestAssured.reset();
    }
}
