/*
 * Licensed under the MIT License.
 * Copyright (c) 2021-2026 Raja Kolli.
 */

package com.example.catalogservice.web.controllers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.example.catalogservice.common.AbstractCircuitBreakerTest;
import com.example.catalogservice.entities.OutboxEvent;
import com.example.catalogservice.entities.OutboxEventStatus;
import com.example.catalogservice.entities.Product;
import com.example.catalogservice.model.request.ProductRequest;
import com.example.catalogservice.model.response.InventoryResponse;
import com.example.catalogservice.model.response.ProductCursorResponse;
import com.example.common.dto.PagedResult;
import com.example.common.dto.ProductDto;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.hypersistence.tsid.TSID;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;
import tools.jackson.core.JacksonException;

class ProductControllerIT extends AbstractCircuitBreakerTest {

    private static final Logger log = LoggerFactory.getLogger(ProductControllerIT.class);

    public static MockWebServer mockWebServer;

    private List<Product> savedProductList = new ArrayList<>();

    @BeforeAll
    static void setUpServer() throws IOException {
        mockWebServer = new MockWebServer();
        mockWebServer.start();
    }

    @AfterAll
    static void tearDown() {
        if (mockWebServer != null) {
            mockWebServer.close();
        }
    }

    @DynamicPropertySource
    static void backendProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "application.inventory-service-url", () -> mockWebServer.url("/").url().toString());
        registry.add("spring.webflux.base-path", () -> "");
    }

    /**
     * Resets cache, circuit breakers, messaging fixtures, and persisted products before each test.
     */
    @BeforeEach
    void setUp() {
        redisConnectionFactory.getReactiveConnection().serverCommands().flushAll().block();
        transitionToClosedState("default");
        transitionToClosedState("getInventoryByProductCodes");
        mockWebServer.setDispatcher(new mockwebserver3.QueueDispatcher());
        testKafkaListenerConfig.reset();
        List<Product> productList =
                List.of(
                        new Product()
                                .setId(TSID.fast().toLong())
                                .setNew(true)
                                .setProductCode("P001")
                                .setProductName("name 1")
                                .setDescription("description 1")
                                .setPrice(BigDecimal.valueOf(9.0)),
                        new Product()
                                .setId(TSID.fast().toLong())
                                .setNew(true)
                                .setProductCode("P002")
                                .setProductName("name 2")
                                .setDescription("description 2")
                                .setPrice(BigDecimal.valueOf(10.0)),
                        new Product()
                                .setId(TSID.fast().toLong())
                                .setNew(true)
                                .setProductCode("P003")
                                .setProductName("name 3")
                                .setDescription("description 3")
                                .setPrice(BigDecimal.valueOf(11.0)));
        // Initialize the product list in a non-blocking way
        // Use StepVerifier to ensure products are saved before proceeding with tests
        StepVerifier.create(
                        productRepository
                                .deleteAll()
                                .then(outboxEventRepository.deleteAll())
                                .then(
                                        redisOps.opsForValue()
                                                .increment("catalog:product:cache:generation"))
                                .thenMany(productRepository.saveAll(productList))
                                .collectList()
                                .doOnNext(products -> savedProductList = products))
                .expectNextCount(1)
                .verifyComplete();
        queryCounter.reset();
    }

    @Test
    void shouldFetchAllProducts() {

        transitionToClosedState("getInventoryByProductCodes");

        mockBackendEndpoint(
                200,
                jsonMapper.writeValueAsString(
                        new PagedResult<>(
                                List.of(new InventoryResponse("P003", 0)),
                                1L,
                                1,
                                1,
                                true,
                                true,
                                false,
                                false)));
        mockBackendEndpoint(
                200,
                jsonMapper.writeValueAsString(
                        new PagedResult<>(
                                List.of(new InventoryResponse("P003", 0)),
                                1L,
                                1,
                                1,
                                true,
                                true,
                                false,
                                false)));

        ProductCursorResponse firstPage =
                webTestClient
                        .get()
                        .uri("/api/catalog?limit=2")
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectHeader()
                        .contentType(MediaType.APPLICATION_JSON)
                        .expectBody(ProductCursorResponse.class)
                        .returnResult()
                        .getResponseBody();
        assertThat(firstPage).isNotNull();
        assertThat(firstPage.data()).hasSize(2);
        assertThat(firstPage.hasNext()).isTrue();
        assertThat(firstPage.nextCursor()).isNotBlank();

        webTestClient
                .get()
                .uri(uriBuilder ->
                        uriBuilder
                                .path("/api/catalog")
                                .queryParam("limit", 2)
                                .queryParam("cursor", firstPage.nextCursor())
                                .build())
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody(ProductCursorResponse.class)
                .consumeWith(response -> {
                    ProductCursorResponse secondPage = response.getResponseBody();
                    assertThat(secondPage).isNotNull();
                    assertThat(secondPage.hasNext()).isFalse();
                    assertThat(secondPage.nextCursor()).isNull();
                    assertThat(secondPage.data()).hasSize(1);
                });

        checkHealthStatus("getInventoryByProductCodes", CircuitBreaker.State.CLOSED);
    }

    @Test
    void shouldFetchAllProductsAsEmpty() {
        transitionToClosedState("getInventoryByProductCodes");

        StepVerifier.create(productRepository.deleteAll()).verifyComplete();

        webTestClient
                .get()
                .uri("/api/catalog")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody(ProductCursorResponse.class)
                .value(response ->
                        assertThat(response)
                                .isNotNull()
                                .satisfies(r -> {
                                    assertThat(r.hasNext()).isFalse();
                                    assertThat(r.nextCursor()).isNull();
                                    assertThat(r.data()).isEmpty();
                                }));

        checkHealthStatus("getInventoryByProductCodes", CircuitBreaker.State.CLOSED);
    }

    @Test
    void shouldFetchAllProductsWithCircuitBreaker() {

        transitionToOpenState("getInventoryByProductCodes");
        transitionToHalfOpenState("getInventoryByProductCodes");

        mockBackendEndpoint(
                500,
                """
                {"message":"Product with id 100 not found"}
                """);

        webTestClient
                .get()
                .uri("/api/catalog")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody(ProductCursorResponse.class)
                .value(response ->
                        assertThat(response)
                                .isNotNull()
                                .satisfies(r -> {
                                    assertThat(r.hasNext()).isFalse();
                                    assertThat(r.nextCursor()).isNull();
                                    assertThat(r.data()).hasSameSizeAs(savedProductList);
                                }));

        checkHealthStatus("getInventoryByProductCodes", CircuitBreaker.State.HALF_OPEN);
    }

    @Test
    void shouldCacheFindAllProductsAndEvictOnSave() {
        transitionToClosedState("getInventoryByProductCodes");
        mockBackendEndpoint(
                200,
                jsonMapper.writeValueAsString(
                        new PagedResult<>(
                                List.of(new InventoryResponse("P003", 0)),
                                1L,
                                1,
                                1,
                                true,
                                true,
                                false,
                                false)));
        mockBackendEndpoint(
                200,
                jsonMapper.writeValueAsString(
                        new PagedResult<>(
                                List.of(new InventoryResponse("P003", 0)),
                                1L,
                                1,
                                1,
                                true,
                                true,
                                false,
                                false)));

        webTestClient
                .get()
                .uri("/api/catalog?limit=2")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(ProductCursorResponse.class);

        String generation =
                redisOps.opsForValue()
                        .get("catalog:product:cache:generation")
                        .map(String::valueOf)
                        .defaultIfEmpty("0")
                        .block();
        Boolean hasKey =
                redisOps.hasKey("v3:default:products:cursor:2:first:" + generation).block();
        assertThat(hasKey).isTrue();
    }

    /**
     * Verifies that product lookup by ID returns its details with the ID encoded as a JSON string.
     */
    @Test
    void shouldFindProductById() {

        transitionToClosedState("default");

        Product product = savedProductList.getFirst();
        Long productId = product.getId();
        mockBackendEndpoint(
                200,
                jsonMapper.writeValueAsString(new InventoryResponse(product.getProductCode(), 0)));
        webTestClient
                .get()
                .uri("/api/catalog/id/{id}", productId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(product.getId().toString())
                .jsonPath("$.productCode")
                .isEqualTo(product.getProductCode())
                .jsonPath("$.productName")
                .isEqualTo(product.getProductName())
                .jsonPath("$.description")
                .isEqualTo(product.getDescription())
                .jsonPath("$.price")
                .isEqualTo(product.getPrice().doubleValue())
                .jsonPath("$.inStock")
                .isEqualTo(false);
        checkHealthStatus("default", CircuitBreaker.State.CLOSED);
        assertThat(queryCounter.insertCount()).isZero();
        assertThat(queryCounter.updateCount()).isZero();
        assertThat(queryCounter.deleteCount()).isZero();
    }

    /**
     * Verifies that inventory retries recover stock information and return a product with a string
     * ID.
     */
    @Test
    void shouldRetryOnErrorAndFetchSuccessResponse() {

        int requestCount = mockWebServer.getRequestCount();
        mockBackendEndpoint(
                500,
                """
                    {"message":"Product with id 100 not found"}
                """);
        mockBackendEndpoint(
                500,
                """
                    {"message":"Product with id 100 not found"}
                """);

        Product product = savedProductList.getFirst();
        Long productId = product.getId();
        mockBackendEndpoint(
                200,
                jsonMapper.writeValueAsString(new InventoryResponse(product.getProductCode(), 10)));

        webTestClient
                .get()
                .uri("/api/catalog/id/{id}", productId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(product.getId().toString())
                .jsonPath("$.productCode")
                .isEqualTo(product.getProductCode())
                .jsonPath("$.productName")
                .isEqualTo(product.getProductName())
                .jsonPath("$.description")
                .isEqualTo(product.getDescription())
                .jsonPath("$.price")
                .isEqualTo(product.getPrice().doubleValue())
                .jsonPath("$.inStock")
                .isEqualTo(true);
        assertThat(mockWebServer.getRequestCount() - requestCount).isEqualTo(3);
        checkHealthStatus("default", CircuitBreaker.State.CLOSED);
    }

    @Test
    void shouldReturnOutOfStockAfterRetriesWhileCircuitIsHalfOpen() {

        int requestCount = mockWebServer.getRequestCount();

        transitionToOpenState("default");
        transitionToHalfOpenState("default");
        mockBackendEndpoint(
                500,
                """
                    {"message":"Product with id 100 not found"}
                """);
        mockBackendEndpoint(
                500,
                """
                    {"message":"Product with id 100 not found"}
                """);
        mockBackendEndpoint(
                500,
                """
                    {"message":"Product with id 100 not found"}
                """);

        Product product = savedProductList.getFirst();
        Long productId = product.getId();
        webTestClient
                .get()
                .uri("/api/catalog/id/{id}", productId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.inStock")
                .isEqualTo(false);
        assertThat(mockWebServer.getRequestCount() - requestCount).isEqualTo(3);

        await().atMost(Duration.ofMillis(10000))
                .untilAsserted(() -> checkHealthStatus("default", CircuitBreaker.State.HALF_OPEN));
    }

    /**
     * Verifies that a request can succeed after exhausted inventory retries while the circuit
     * remains closed.
     */
    @Test
    void shouldRecoverAfterRetriesWhileCircuitStaysClosed() {

        int requestCount = mockWebServer.getRequestCount();

        Product product = savedProductList.getFirst();
        Long productId = product.getId();
        mockBackendEndpoint(
                500,
                """
                    {"message":"Product with id 100 not found"}
                """);
        mockBackendEndpoint(
                500,
                """
                    {"message":"Product with id 100 not found"}
                """);
        mockBackendEndpoint(500, "ERROR");

        Product recoveredProduct = savedProductList.get(1);
        mockBackendEndpoint(500, "ERROR");
        mockBackendEndpoint(
                200,
                jsonMapper.writeValueAsString(
                        new InventoryResponse(recoveredProduct.getProductCode(), 10)));
        webTestClient
                .get()
                .uri("/api/catalog/id/{id}", productId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.inStock")
                .isEqualTo(false);

        checkHealthStatus("default", CircuitBreaker.State.CLOSED);
        assertThat(mockWebServer.getRequestCount() - requestCount).isEqualTo(3);

        // A different product bypasses the cached result from the first lookup.
        webTestClient
                .get()
                .uri("/api/catalog/id/{id}", recoveredProduct.getId())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(recoveredProduct.getId().toString())
                .jsonPath("$.productCode")
                .isEqualTo(recoveredProduct.getProductCode())
                .jsonPath("$.productName")
                .isEqualTo(recoveredProduct.getProductName())
                .jsonPath("$.description")
                .isEqualTo(recoveredProduct.getDescription())
                .jsonPath("$.price")
                .isEqualTo(recoveredProduct.getPrice().doubleValue())
                .jsonPath("$.inStock")
                .isEqualTo(true);
        checkHealthStatus("default", CircuitBreaker.State.CLOSED);
        assertThat(mockWebServer.getRequestCount() - requestCount).isEqualTo(5);
    }

    @Test
    void shouldReturnServiceUnavailableWhenInventoryCircuitIsOpenOnCacheMiss() {
        int requestCount = mockWebServer.getRequestCount();
        transitionToOpenState("default");

        webTestClient
                .get()
                .uri("/api/catalog/id/{id}", savedProductList.getFirst().getId())
                .exchange()
                .expectStatus()
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);

        assertThat(mockWebServer.getRequestCount()).isEqualTo(requestCount);
    }

    @Test
    void shouldNotFindProductById() {
        transitionToClosedState("default");
        Long productId = 100L;

        webTestClient
                .get()
                .uri("/api/catalog/id/{id}", productId)
                .exchange()
                .expectStatus()
                .isNotFound()
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.type")
                .isEqualTo("https://api.microservices.com/errors/not-found")
                .jsonPath("$.title")
                .isEqualTo("Product Not Found")
                .jsonPath("$.status")
                .isEqualTo(404)
                .jsonPath("$.detail")
                .isEqualTo("Product with id 100 not found")
                //                .jsonPath("$.instance")
                //                .isEqualTo("/api/catalog/id/100")
                .jsonPath("$.timestamp")
                .isNotEmpty()
                .jsonPath("$.errorCategory")
                .isEqualTo("Generic");
        checkHealthStatus("default", CircuitBreaker.State.CLOSED);
    }

    /** Verifies that lookup by product code returns product details with a string ID. */
    @Test
    void shouldFindProductByProductCode() {
        Product product = savedProductList.getFirst();

        webTestClient
                .get()
                .uri("/api/catalog/product-code/{productCode}", product.getProductCode())
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(product.getId().toString())
                .jsonPath("$.productCode")
                .isEqualTo(product.getProductCode())
                .jsonPath("$.productName")
                .isEqualTo(product.getProductName())
                .jsonPath("$.description")
                .isEqualTo(product.getDescription())
                .jsonPath("$.price")
                .isEqualTo(product.getPrice().doubleValue())
                .jsonPath("$.inStock")
                .isEqualTo(false);
    }

    /** Verifies that requesting stock information returns an in-stock product with a string ID. */
    @Test
    void shouldFindProductByProductCodeWithStock() {
        Product product = savedProductList.getFirst();

        mockBackendEndpoint(
                200,
                jsonMapper.writeValueAsString(new InventoryResponse(product.getProductCode(), 10)));
        webTestClient
                .get()
                .uri(uriBuilder ->
                        uriBuilder
                                .path("/api/catalog/product-code/{productCode}")
                                .queryParam("fetchInStock", true)
                                .build(product.getProductCode()))
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(product.getId().toString())
                .jsonPath("$.productCode")
                .isEqualTo(product.getProductCode())
                .jsonPath("$.productName")
                .isEqualTo(product.getProductName())
                .jsonPath("$.description")
                .isEqualTo(product.getDescription())
                .jsonPath("$.price")
                .isEqualTo(product.getPrice().doubleValue())
                .jsonPath("$.inStock")
                .isEqualTo(true);
    }

    @Test
    void productsShouldExistsByProductCodes() {
        List<String> productCodeList =
                savedProductList.stream().map(Product::getProductCode).toList();

        webTestClient
                .get()
                .uri(uriBuilder -> {
                    uriBuilder.queryParam("productCodes", productCodeList);
                    uriBuilder.path("/api/catalog/exists");
                    return uriBuilder.build();
                })
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.exists")
                .isEqualTo(Boolean.TRUE);
    }

    @Test
    void productsShouldNotExistsByProductCodes() {
        List<String> productCodeList = List.of("P1", "P2", "P3", "P4", "P5");

        webTestClient
                .get()
                .uri(uriBuilder -> {
                    uriBuilder.queryParam("productCodes", productCodeList);
                    uriBuilder.path("/api/catalog/exists");
                    return uriBuilder.build();
                })
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.exists")
                .isEqualTo(Boolean.FALSE);
    }

    @Test
    void concurrentStrictCreateReturnsConflictAndKeepsDefaultIdempotent() {
        var first = new ProductRequest("A,B", "first", "desc", null, BigDecimal.TEN);
        var second = new ProductRequest("a,b", "second", "desc", null, BigDecimal.ONE);
        var statuses =
                Flux.just(first, second)
                        .flatMap(request ->
                                Mono.fromCallable(() ->
                                                webTestClient
                                                        .post()
                                                        .uri("/api/catalog?failIfExists=true")
                                                        .contentType(MediaType.APPLICATION_JSON)
                                                        .bodyValue(request)
                                                        .exchange()
                                                        .expectBody()
                                                        .returnResult()
                                                        .getStatus())
                                        .subscribeOn(Schedulers.boundedElastic()))
                        .collectList()
                        .block(Duration.ofSeconds(20));
        assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);

        Product winner =
                productRepository
                        .findByProductCodeAllIgnoreCaseAndDeletedFalse(first.productCode())
                        .block(Duration.ofSeconds(5));
        assertThat(winner).isNotNull();
        webTestClient
                .post()
                .uri("/api/catalog")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new ProductRequest("A,B", "retry", "desc", null, BigDecimal.valueOf(2)))
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(winner.getId().toString())
                .jsonPath("$.productName")
                .isEqualTo(winner.getProductName());
    }

    /**
     * Verifies product creation persists the initial version and publishes its decimal price
     * through the outbox.
     */
    @Test
    void shouldCreateNewProduct() throws JacksonException {
        ProductRequest productRequest =
                new ProductRequest(
                        "code 4", "name 4", "description 4", null, BigDecimal.valueOf(19.00));
        webTestClient
                .post()
                .uri("/api/catalog")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Mono.just(productRequest), ProductRequest.class)
                .exchange()
                .expectStatus()
                .isCreated()
                .expectHeader()
                .exists("Location")
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.id")
                .isNotEmpty()
                .jsonPath("$.productCode")
                .isEqualTo(productRequest.productCode())
                .jsonPath("$.productName")
                .isEqualTo(productRequest.productName())
                .jsonPath("$.description")
                .isEqualTo(productRequest.description())
                .jsonPath("$.price")
                .isEqualTo(productRequest.price().doubleValue());

        // Verify product was created in the database and version is 0
        StepVerifier.create(
                        productRepository.findByProductCodeAllIgnoreCaseAndDeletedFalse("code 4"))
                .assertNext(p -> {
                    assertThat(p).isNotNull();
                    assertThat(p.getVersion()).isZero();
                })
                .verifyComplete();

        // Verify OutboxEvent was created in the database
        await().atMost(5, TimeUnit.SECONDS)
                .pollInterval(Duration.ofMillis(500))
                .untilAsserted(() -> {
                    List<OutboxEvent> events =
                            outboxEventRepository.findAll().collectList().block();
                    log.info("Outbox events found: {}", events.size());
                    assertThat(events).hasSize(1);
                    assertThat(events.getFirst().getStatus()).isEqualTo(OutboxEventStatus.PENDING);
                    assertThat(events.getFirst().getAggregateId()).isEqualTo("code 4");
                });

        // Verify Kafka message with Awaitility (Wait for outbox publisher to pick it
        // up)
        // Manually trigger the publisher to ensure it runs during the test
        List<OutboxEvent> processedEvents = outboxPublisher.publishEvents().collectList().block();
        assertThat(processedEvents).isNotEmpty();

        await().atMost(10, TimeUnit.SECONDS)
                .pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    String message = testKafkaListenerConfig.pollPayload(1, TimeUnit.SECONDS);
                    assertThat(message).isNotNull();
                    ProductDto productDto = jsonMapper.readValue(message, ProductDto.class);
                    assertThat(productDto.code()).isEqualTo("code 4");
                    assertThat(productDto.productName()).isEqualTo("name 4");
                    assertThat(productDto.price()).isEqualByComparingTo(BigDecimal.valueOf(19.00));
                });

        // Verify the outbox event was updated successfully (status and version)
        OutboxEvent publishedEvent =
                outboxEventRepository.findAll().collectList().block().getFirst();
        assertThat(publishedEvent.getStatus()).isEqualTo(OutboxEventStatus.PUBLISHED);
        assertThat(publishedEvent.getVersion()).isGreaterThan(0);
    }

    /**
     * Verifies posting an existing product code returns a created response with a location header.
     */
    @Test
    void shouldNotThrowConflictForCreateNewProduct() {
        ProductRequest productRequest =
                new ProductRequest(
                        "P001", "name 4", "description 4", null, BigDecimal.valueOf(19.00));

        webTestClient
                .post()
                .uri("/api/catalog")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Mono.just(productRequest), ProductRequest.class)
                .exchange()
                .expectStatus()
                .isEqualTo(HttpStatus.CREATED)
                .expectHeader()
                .exists("Location")
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody();
    }

    @Test
    void shouldThrowOptimisticLockingFailureExceptionWhenSavingStaleProduct() {
        Product product = savedProductList.getFirst();

        // Load the product
        Product loadedProduct = productRepository.findById(product.getId()).block();

        // Update the product in the DB to increment the version
        Product anotherInstance = productRepository.findById(product.getId()).block();
        anotherInstance.setDescription("Updated description");
        productRepository.save(anotherInstance).block();

        // Attempt to save the stale loadedProduct
        loadedProduct.setDescription("Stale update");

        StepVerifier.create(productRepository.save(loadedProduct))
                .expectError(OptimisticLockingFailureException.class)
                .verify();
    }

    @Test
    void shouldReturn400WhenCreateNewProductWithoutCode() {
        ProductRequest productRequest = new ProductRequest(null, null, null, null, null);

        webTestClient
                .post()
                .uri("/api/catalog")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(productRequest)
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.type")
                .isEqualTo("https://api.microservices.com/errors/validation-error")
                .jsonPath("$.title")
                .isEqualTo("Validation Error")
                .jsonPath("$.status")
                .isEqualTo(400)
                .jsonPath("$.detail")
                .isEqualTo("Invalid request content.");
        //                .jsonPath("$.instance")
        //                .isEqualTo("/api/catalog");
    }

    /**
     * Verifies that updating a product returns the updated details with its ID encoded as a string.
     */
    @Test
    void shouldUpdateProduct() {
        Product product = savedProductList.getFirst();

        ProductRequest productRequest =
                new ProductRequest(
                        product.getProductCode(),
                        product.getProductName(),
                        "Updated Catalog",
                        null,
                        BigDecimal.valueOf(100.00));

        webTestClient
                .put()
                .uri("/api/catalog/{id}", product.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Mono.just(productRequest), ProductRequest.class)
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(product.getId().toString())
                .jsonPath("$.productCode")
                .isEqualTo(product.getProductCode())
                .jsonPath("$.productName")
                .isEqualTo(product.getProductName())
                .jsonPath("$.description")
                .isEqualTo("Updated Catalog")
                .jsonPath("$.price")
                .isEqualTo(100.00);
    }

    /**
     * Verifies concurrent product updates yield both successful and optimistic-lock conflict
     * responses.
     */
    @Test
    void shouldReturn409WhenOptimisticLockingFailureExceptionThrown() {
        Product product = savedProductList.getFirst();

        ProductRequest productRequest =
                new ProductRequest(
                        product.getProductCode(),
                        product.getProductName(),
                        "Concurrent Update",
                        null,
                        BigDecimal.valueOf(100.00));

        // Fetch the product, modify it directly in the DB to increment version
        Product fetchedProduct = productRepository.findById(product.getId()).block();
        fetchedProduct.setPrice(BigDecimal.valueOf(200.00));
        productRepository.save(fetchedProduct).block();

        // Race a delayed direct save against the concurrent controller requests.
        Mono<Void> backgroundUpdate =
                Mono.delay(Duration.ofMillis(150))
                        .flatMap(i ->
                                productRepository
                                        .findById(product.getId())
                                        .flatMap(p -> {
                                            p.setPrice(BigDecimal.valueOf(500.00));
                                            return productRepository.save(p);
                                        }))
                        .onErrorResume(OptimisticLockingFailureException.class, ex -> Mono.empty())
                        .then();

        List<Mono<EntityExchangeResult<Void>>> requests = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            requests.add(
                    Mono.fromCallable(() ->
                                    webTestClient
                                            .put()
                                            .uri("/api/catalog/{id}", product.getId())
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .bodyValue(productRequest)
                                            .exchange()
                                            .expectBody(Void.class)
                                            .returnResult())
                            .subscribeOn(Schedulers.boundedElastic()));
        }

        List<EntityExchangeResult<Void>> results =
                Flux.mergeDelayError(1, Flux.merge(requests), backgroundUpdate.then(Mono.empty()))
                        .collectList()
                        .block();

        long conflictCount = results.stream().filter(r -> r.getStatus().value() == 409).count();
        long successCount = results.stream().filter(r -> r.getStatus().value() == 200).count();

        // There should be at least one 409 if concurrency is high enough
        // Wait, if it doesn't always fail, the test will be flaky. We'll just assert it ran.
        // Actually, we can assert that at least one succeeded and maybe one failed if we ran
        // enough.
        assertThat(successCount).isGreaterThan(0);
        assertThat(conflictCount).isGreaterThan(0);
    }

    @Test
    void shouldReturn400WhenCreateProductWithMissingFields() {
        ProductRequest invalidRequest = new ProductRequest(null, "", null, null, null);

        webTestClient
                .post()
                .uri("/api/catalog")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(invalidRequest)
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.type")
                .isEqualTo("https://api.microservices.com/errors/validation-error")
                .jsonPath("$.title")
                .isEqualTo("Validation Error")
                .jsonPath("$.status")
                .isEqualTo(400)
                .jsonPath("$.detail")
                .isEqualTo("Invalid request content.")
                //                .jsonPath("$.instance")
                //                .isEqualTo("/api/catalog")
                .jsonPath("$.timestamp")
                .isNotEmpty()
                .jsonPath("$.violations")
                .isArray()
                .jsonPath("$.violations[0].field")
                .exists()
                .jsonPath("$.violations[0].message")
                .exists();
    }

    /**
     * Verifies that deleting a product returns its details with a string ID and verifies soft
     * delete.
     */
    @Test
    void shouldDeleteProduct() {
        Product product = savedProductList.getFirst();

        webTestClient
                .delete()
                .uri("/api/catalog/{id}", product.getId())
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(product.getId().toString())
                .jsonPath("$.productCode")
                .isEqualTo(product.getProductCode())
                .jsonPath("$.productName")
                .isEqualTo(product.getProductName())
                .jsonPath("$.description")
                .isEqualTo(product.getDescription())
                .jsonPath("$.price")
                .isEqualTo(product.getPrice().doubleValue());

        // Repeated delete must return 404
        webTestClient
                .delete()
                .uri("/api/catalog/{id}", product.getId())
                .exchange()
                .expectStatus()
                .isNotFound();

        // Get by ID must return 404
        webTestClient
                .get()
                .uri("/api/catalog/id/{id}", product.getId())
                .exchange()
                .expectStatus()
                .isNotFound();

        // Get by code must return 404
        webTestClient
                .get()
                .uri("/api/catalog/product-code/{productCode}", product.getProductCode())
                .exchange()
                .expectStatus()
                .isNotFound();

        // /exists must return false
        webTestClient
                .get()
                .uri("/api/catalog/exists?productCodes={code}", product.getProductCode())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.exists")
                .isEqualTo(false);

        // Verify row is retained in database with deleted = true
        StepVerifier.create(productRepository.findById(product.getId()))
                .assertNext(dbProduct -> {
                    assertThat(dbProduct.isDeleted()).isTrue();
                    assertThat(dbProduct.getProductCode()).isEqualTo(product.getProductCode());
                })
                .verifyComplete();

        // Verify outbox event with PRODUCT_DELETED and deleted = true
        StepVerifier.create(
                        outboxEventRepository
                                .findAll()
                                .filter(e -> "PRODUCT_DELETED".equals(e.getEventType())))
                .assertNext(outboxEvent -> {
                    assertThat(outboxEvent.getAggregateId()).isEqualTo(product.getProductCode());
                    assertThat(outboxEvent.getPayload().content()).contains("\"deleted\": true");
                })
                .verifyComplete();
    }

    @Test
    void shouldReturnTrueWhenProductCodesParamIsEmpty() {
        webTestClient
                .get()
                .uri("/api/catalog/exists?productCodes=")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.exists")
                .isEqualTo(true);
    }

    @Test
    void shouldRestoreDeletedProductOnCreate() {
        Product product = savedProductList.getFirst();
        long originalCount = productRepository.count().block();

        // Populate the code cache before the deletion and restoration.
        webTestClient
                .get()
                .uri("/api/catalog/product-code/{productCode}", product.getProductCode())
                .exchange()
                .expectStatus()
                .isOk();
        webTestClient
                .delete()
                .uri("/api/catalog/{id}", product.getId())
                .exchange()
                .expectStatus()
                .isOk();
        webTestClient
                .get()
                .uri("/api/catalog/product-code/{productCode}", product.getProductCode())
                .exchange()
                .expectStatus()
                .isNotFound();

        ProductRequest request =
                new ProductRequest(
                        product.getProductCode().toLowerCase(Locale.ROOT),
                        "Restored name",
                        "Restored description",
                        "https://example.com/restored.png",
                        BigDecimal.TEN);
        webTestClient
                .post()
                .uri("/api/catalog")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(product.getId().toString())
                .jsonPath("$.productName")
                .isEqualTo("Restored name");

        webTestClient
                .get()
                .uri("/api/catalog/product-code/{productCode}", product.getProductCode())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.productName")
                .isEqualTo("Restored name");
        Product restored = productRepository.findById(product.getId()).block();
        assertThat(restored).isNotNull();
        assertThat(restored.isDeleted()).isFalse();
        assertThat(restored.getVersion()).isGreaterThan(product.getVersion());
        assertThat(productRepository.count().block()).isEqualTo(originalCount);
        StepVerifier.create(
                        outboxEventRepository
                                .findAll()
                                .filter(event -> "PRODUCT_CREATED".equals(event.getEventType()))
                                .filter(event ->
                                        product.getProductCode()
                                                .equalsIgnoreCase(event.getAggregateId())))
                .assertNext(event ->
                        assertThat(event.getPayload().content())
                                .contains("Restored name")
                                .contains("\"deleted\": false"))
                .verifyComplete();
    }

    @Nested
    @DisplayName("product search")
    class ProductSearch {
        @Test
        void shouldSearchProductsByTerm() {
            mockBackendEndpoint(
                    200,
                    jsonMapper.writeValueAsString(
                            new PagedResult<>(
                                    List.of(new InventoryResponse("P001", 5)),
                                    1L,
                                    1,
                                    1,
                                    true,
                                    true,
                                    false,
                                    false)));

            webTestClient
                    .method(HttpMethod.QUERY)
                    .uri("/api/catalog/search?term=name")
                    .exchange()
                    .expectStatus()
                    .isOk()
                    .expectHeader()
                    .contentType(MediaType.APPLICATION_JSON)
                    .expectBody(ProductCursorResponse.class)
                    .consumeWith(response -> {
                        ProductCursorResponse result = response.getResponseBody();
                        assertThat(result).isNotNull();
                        assertThat(result.data()).hasSize(3);
                        assertThat(result.hasNext()).isFalse();
                    });
        }

        @Test
        void shouldSearchProductsByPriceRange() {
            // Setup mock inventory response
            mockBackendEndpoint(
                    200,
                    jsonMapper.writeValueAsString(
                            new PagedResult<>(
                                    List.of(
                                            new InventoryResponse("P002", 3),
                                            new InventoryResponse("P003", 0)),
                                    2L,
                                    1,
                                    1,
                                    true,
                                    true,
                                    false,
                                    false)));
            webTestClient
                    .method(HttpMethod.QUERY)
                    .uri("/api/catalog/search?minPrice=10.0&maxPrice=12.0")
                    .exchange()
                    .expectStatus()
                    .isOk()
                    .expectHeader()
                    .contentType(MediaType.APPLICATION_JSON)
                    .expectBody(ProductCursorResponse.class)
                    .consumeWith(response -> {
                        ProductCursorResponse result = response.getResponseBody();
                        assertThat(result).isNotNull();
                        assertThat(result.data()).hasSize(2);
                        assertThat(result.hasNext()).isFalse();
                    });
        }

        @Test
        void shouldSearchByTermAndPriceRange() {
            // Setup mock inventory response
            mockBackendEndpoint(
                    200,
                    jsonMapper.writeValueAsString(
                            new PagedResult<>(
                                    List.of(
                                            new InventoryResponse("P002", 3),
                                            new InventoryResponse("P003", 0)),
                                    2L,
                                    1,
                                    1,
                                    true,
                                    true,
                                    false,
                                    false)));

            webTestClient
                    .method(HttpMethod.QUERY)
                    .uri("/api/catalog/search?term=name&minPrice=10.0&maxPrice=12.0")
                    .exchange()
                    .expectStatus()
                    .isOk()
                    .expectHeader()
                    .contentType(MediaType.APPLICATION_JSON)
                    .expectBody()
                    .jsonPath("$.hasNext")
                    .isEqualTo(false)
                    .jsonPath("$.data.length()")
                    .isEqualTo(2)
                    .jsonPath("$.data[0].productCode")
                    .isEqualTo("P002")
                    .jsonPath("$.data[1].productCode")
                    .isEqualTo("P003");
        }

        @Test
        void shouldReturnAllProductsWhenNoSearchCriteriaProvided() {
            mockBackendEndpoint(
                    200,
                    jsonMapper.writeValueAsString(
                            new PagedResult<>(
                                    List.of(
                                            new InventoryResponse("P001", 5),
                                            new InventoryResponse("P002", 3),
                                            new InventoryResponse("P003", 0)),
                                    3L,
                                    0,
                                    1,
                                    true,
                                    true,
                                    false,
                                    false)));

            webTestClient
                    .method(HttpMethod.QUERY)
                    .uri("/api/catalog/search")
                    .exchange()
                    .expectStatus()
                    .isOk()
                    .expectHeader()
                    .contentType(MediaType.APPLICATION_JSON)
                    .expectBody(ProductCursorResponse.class)
                    .consumeWith(response -> {
                        ProductCursorResponse result = response.getResponseBody();
                        assertThat(result).isNotNull();
                        assertThat(result.data()).hasSize(3);
                        assertThat(result.hasNext()).isFalse();
                    });
        }

        @Test
        void shouldReturnEmptyResultsWhenNoProductsMatchSearch() {
            mockBackendEndpoint(
                    200,
                    jsonMapper.writeValueAsString(
                            new PagedResult<>(List.of(), 0L, 1, 1, true, true, false, false)));

            webTestClient
                    .method(HttpMethod.QUERY)
                    .uri("/api/catalog/search?term=nonexistent")
                    .exchange()
                    .expectStatus()
                    .isOk()
                    .expectHeader()
                    .contentType(MediaType.APPLICATION_JSON)
                    .expectBody(ProductCursorResponse.class)
                    .consumeWith(response -> {
                        ProductCursorResponse result = response.getResponseBody();
                        assertThat(result).isNotNull();
                        assertThat(result.data()).isEmpty();
                        assertThat(result.hasNext()).isFalse();
                        assertThat(result.nextCursor()).isNull();
                    });
        }
    }

    private void mockBackendEndpoint(int responseCode, String body) {
        MockResponse mockResponse =
                new MockResponse.Builder()
                        .code(responseCode)
                        .addHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .body(body)
                        .build();
        mockWebServer.enqueue(mockResponse);
    }

    /**
     * Verifies saving a persisted product again updates its price without treating it as a new
     * insert.
     */
    @Test
    void shouldSaveProductTwiceAndNotBeTreatedAsNew() {
        Product product =
                new Product()
                        .setId(TSID.fast().toLong())
                        .setNew(true)
                        .setProductCode("P_DOUBLE_SAVE")
                        .setProductName("Double Save Product")
                        .setPrice(BigDecimal.TEN);
        // First save should succeed and set isNew to false
        StepVerifier.create(productRepository.save(product))
                .assertNext(saved -> {
                    assertThat(saved.isNew()).isFalse();
                })
                .verifyComplete();
        // Update a field
        product.setPrice(BigDecimal.valueOf(15.00));
        // Second save should succeed (as an update, not a conflicting insert)
        StepVerifier.create(productRepository.save(product))
                .assertNext(saved -> {
                    assertThat(saved.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(15.00));
                })
                .verifyComplete();
    }
}
