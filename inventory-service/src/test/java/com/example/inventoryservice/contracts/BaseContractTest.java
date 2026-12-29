/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.inventoryservice.contracts;

import io.github.rajadilipkolli.common.test.CommonKafkaContainersConfig;
import io.github.rajadilipkolli.common.test.CommonPostgresqlContainersConfig;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

/** Base test class for Spring Cloud Contract verification in {@code inventory-service}. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import({CommonPostgresqlContainersConfig.class, CommonKafkaContainersConfig.class})
// The list, update, and delete contracts share the seeded P001 row.
@Sql(
        statements = {
            "SET LOCAL app.current_tenant = 'default'",
            "UPDATE inventory SET deleted = false, quantity = 50000, reserved_items = 5 "
                    + "WHERE id = 1 AND tenant_id = 'default'"
        },
        config = @SqlConfig(transactionMode = SqlConfig.TransactionMode.ISOLATED))
public abstract class BaseContractTest {

    @LocalServerPort private int port;

    @BeforeEach
    void setupContractTest() {
        RestAssured.port = port;
    }

    @AfterEach
    void resetContractClient() {
        RestAssured.reset();
    }
}
