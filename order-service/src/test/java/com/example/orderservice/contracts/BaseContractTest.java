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
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

/** Base test class for Spring Cloud Contract verification in {@code order-service}. */
@Sql(
        scripts = "/contracts-fixtures/orders.sql",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS,
        config = @SqlConfig(transactionMode = SqlConfig.TransactionMode.ISOLATED))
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
