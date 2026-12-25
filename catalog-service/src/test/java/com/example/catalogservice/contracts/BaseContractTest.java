/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.contracts;

import static org.mockito.BDDMockito.given;

import com.example.catalogservice.model.response.ProductResponse;
import com.example.catalogservice.services.ProductService;
import com.example.catalogservice.web.controllers.ProductController;
import com.example.common.dto.PagedResult;
import io.restassured.module.webtestclient.RestAssuredWebTestClient;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webflux.autoconfigure.HttpHandlerAutoConfiguration;
import org.springframework.boot.webflux.test.autoconfigure.WebFluxTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.server.reactive.HttpHandler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.HttpHandlerConnector;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

/** Base test class for Spring Cloud Contract verification in {@code catalog-service}. */
@WebFluxTest(
        controllers = ProductController.class,
        properties = "spring.cloud.config.enabled=false")
@ImportAutoConfiguration(HttpHandlerAutoConfiguration.class)
public abstract class BaseContractTest {

    @Autowired private HttpHandler httpHandler;

    @MockitoBean private ProductService productService;

    @BeforeEach
    void setupContractTest() {
        // Use Boot's HTTP handler so the mock exchange honors the configured WebFlux base path.
        RestAssuredWebTestClient.webTestClient(
                WebTestClient.bindToServer(new HttpHandlerConnector(httpHandler)).build());
        var product =
                new ProductResponse(
                        1L, "P001", "Sample Product", null, null, new BigDecimal("49.99"), true);
        given(productService.findAllProducts(0, 10, "id", "asc"))
                .willReturn(Mono.just(new PagedResult<>(new PageImpl<>(List.of(product)))));
    }

    @AfterEach
    void resetContractClient() {
        RestAssuredWebTestClient.reset();
    }
}
