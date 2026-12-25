/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.contracts;

import io.restassured.RestAssured;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/** Base test class for Spring Cloud Contract verification in {@code catalog-service}. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class BaseContractTest {

    @LocalServerPort private int port;

    @Value("${spring.webflux.base-path:}")
    private String basePath;

    @BeforeEach
    void setupContractTest() {
        RestAssured.baseURI = "http://localhost:" + port;
        RestAssured.basePath = basePath;
    }
}
