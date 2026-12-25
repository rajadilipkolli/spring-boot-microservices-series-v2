/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.api.gateway.contracts;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

import com.example.api.gateway.config.ContainerConfig;
import com.github.tomakehurst.wiremock.WireMockServer;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.cloud.contract.stubrunner.spring.AutoConfigureStubRunner;
import org.springframework.cloud.contract.stubrunner.spring.StubRunnerProperties;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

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

    private static final WireMockServer downstream =
            new WireMockServer(wireMockConfig().dynamicPort());

    static {
        downstream.start();
        downstream.stubFor(
                get(urlPathEqualTo("/payment-service/api/customers/name/retail"))
                        .willReturn(
                                okJson(
                                        """
                                        {"customerId":"1","name":"retail","email":"retail@example.com"}
                                        """)));
        downstream.stubFor(
                get(urlPathEqualTo("/catalog-service/api/catalog"))
                        .withQueryParam("pageNo", equalTo("0"))
                        .willReturn(
                                okJson(
                                        """
                                        {"data":[{"id":"1","productCode":"P001","productName":"Sample Product","price":49.99,"inStock":true}],"totalElements":1,"pageNumber":1,"totalPages":1,"isFirst":true,"isLast":true,"hasNext":false,"hasPrevious":false}
                                        """)));
        downstream.stubFor(
                post(urlEqualTo("/order-service/api/orders"))
                        .withRequestBody(
                                matchingJsonPath("$.items[0].productCode", equalTo("P001")))
                        .willReturn(
                                aResponse()
                                        .withStatus(201)
                                        .withHeader("Content-Type", "application/json")
                                        .withBody(
                                                """
                                                {"orderId":"1001","customerId":"1","status":"NEW"}
                                                """)));
    }

    @DynamicPropertySource
    static void downstreamRoutes(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.cloud.discovery.client.simple.instances.order-service[0].uri",
                downstream::baseUrl);
        registry.add(
                "spring.cloud.discovery.client.simple.instances.catalog-service[0].uri",
                downstream::baseUrl);
        registry.add(
                "spring.cloud.discovery.client.simple.instances.payment-service[0].uri",
                downstream::baseUrl);
    }

    @LocalServerPort private int port;

    @BeforeEach
    void setupContractTest() {
        RestAssured.baseURI = "http://localhost:" + port;
    }

    @AfterEach
    void resetContractClient() {
        RestAssured.reset();
    }

    @AfterAll
    static void stopDownstream() {
        downstream.stop();
    }
}
