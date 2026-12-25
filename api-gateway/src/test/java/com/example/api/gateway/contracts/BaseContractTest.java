/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.api.gateway.contracts;

import static io.restassured.config.RedirectConfig.redirectConfig;

import com.example.api.gateway.config.ContainerConfig;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.contract.stubrunner.spring.AutoConfigureStubRunner;
import org.springframework.cloud.contract.stubrunner.spring.StubRunnerProperties;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base test class for Spring Cloud Contract verification in {@code api-gateway}. Loads downstream
 * provider stubs via Stub Runner and configures RestAssured against the running gateway test
 * server.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.cloud.discovery.reactive.enabled=true",
            "spring.cloud.gateway.server.webflux.discovery.locator.enabled=false"
        })
@AutoConfigureStubRunner(
        ids = {
            "com.example.catalogservice:catalog-service:+:stubs:0",
            "com.example.orderservice:order-service:+:stubs:0",
            "com.example.paymentservice:payment-service:+:stubs:0",
            "com.example.inventoryservice:inventory-service:+:stubs:0"
        },
        stubsMode = StubRunnerProperties.StubsMode.LOCAL)
@ActiveProfiles("test")
@Import(ContainerConfig.class)
public abstract class BaseContractTest {

    @LocalServerPort private int port;

    @BeforeEach
    void setupContractTest() {
        RestAssured.baseURI = "http://localhost:" + port;
        RestAssured.config = RestAssured.config().redirect(redirectConfig().followRedirects(false));
    }

    @AfterEach
    void resetContractClient() {
        RestAssured.reset();
    }
}
