/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.inventoryservice.contracts;

import com.example.inventoryservice.inventory.shared.NonSQLContainersConfig;
import com.example.inventoryservice.inventory.shared.SQLContainersConfig;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** Base test class for Spring Cloud Contract verification in {@code inventory-service}. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import({SQLContainersConfig.class, NonSQLContainersConfig.class})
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
