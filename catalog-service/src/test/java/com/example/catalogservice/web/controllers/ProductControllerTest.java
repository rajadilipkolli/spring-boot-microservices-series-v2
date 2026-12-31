/*
 * Licensed under the MIT License.
 * Copyright (c) 2021-2026 Raja Kolli.
 */

package com.example.catalogservice.web.controllers;

import static com.example.catalogservice.utils.AppConstants.PROFILE_TEST;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.example.catalogservice.entities.Product;
import com.example.catalogservice.exception.ProductNotFoundException;
import com.example.catalogservice.model.request.ProductRequest;
import com.example.catalogservice.model.response.ProductCursorResponse;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.catalogservice.services.ProductGeneratorService;
import com.example.catalogservice.services.ProductService;
import com.example.common.dto.ProductDto;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webflux.test.autoconfigure.WebFluxTest;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

@WebFluxTest(controllers = {ProductController.class, ProductMockGeneratorController.class})
@ActiveProfiles({PROFILE_TEST})
class ProductControllerTest {

    @Autowired private WebTestClient webTestClient;

    @MockitoBean private ProductService productService;

    @MockitoBean private ProductGeneratorService productGeneratorService;

    private List<ProductResponse> productResponseList;

    /** Creates product response fixtures with decimal prices for controller tests. */
    @BeforeEach
    void setUp() {
        this.productResponseList = new ArrayList<>();
        this.productResponseList.add(
                new ProductResponse(
                        1L,
                        "code 1",
                        "name 1",
                        "description 1",
                        null,
                        BigDecimal.valueOf(9.00),
                        true));
        this.productResponseList.add(
                new ProductResponse(
                        2L,
                        "code 2",
                        "name 2",
                        "description 2",
                        null,
                        BigDecimal.valueOf(1.00),
                        true));
        this.productResponseList.add(
                new ProductResponse(
                        3L,
                        "code 3",
                        "name 3",
                        "description 3",
                        null,
                        BigDecimal.valueOf(1.00),
                        true));
    }

    @Test
    void shouldReturnConsistentContentTooLargeProblem() {
        given(productService.findAllProducts(10, null))
                .willReturn(Mono.error(new DataBufferLimitException("Request limit exceeded")));

        webTestClient
                .get()
                .uri("/api/catalog")
                .exchange()
                .expectStatus()
                .isEqualTo(413)
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo(413)
                .jsonPath("$.title")
                .isEqualTo("Content Too Large")
                .jsonPath("$.type")
                .isEqualTo("https://api.microservices.com/errors/content-too-large");
    }

    @Test
    void shouldFetchAllProducts() {
        ProductCursorResponse cursorPage =
                new ProductCursorResponse(productResponseList, false, null);
        given(productService.findAllProducts(10, null)).willReturn(Mono.just(cursorPage));

        webTestClient
                .get()
                .uri("/api/catalog")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(ProductCursorResponse.class)
                .value(response ->
                        assertThat(response)
                                .isNotNull()
                                .satisfies(r -> {
                                    assertThat(r.hasNext()).isFalse();
                                    assertThat(r.nextCursor()).isNull();
                                    assertThat(r.data()).hasSameSizeAs(productResponseList);
                                }));
    }

    /**
     * Verifies that product lookup by ID returns its details with the ID encoded as a JSON string.
     */
    @Test
    void shouldFindProductById() {
        Long productId = 1L;
        ProductResponse productResponse =
                new ProductResponse(
                        productId,
                        "code 1",
                        "name 1",
                        "description 1",
                        null,
                        BigDecimal.valueOf(1.00),
                        true);
        given(productService.findProductById(productId)).willReturn(Mono.just(productResponse));

        webTestClient
                .get()
                .uri("/api/catalog/id/{id}", productId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(productResponse.id().toString())
                .jsonPath("$.productCode")
                .isEqualTo(productResponse.productCode())
                .jsonPath("$.productName")
                .isEqualTo(productResponse.productName())
                .jsonPath("$.description")
                .isEqualTo(productResponse.description())
                .jsonPath("$.price")
                .isEqualTo(productResponse.price());
    }

    @Test
    void shouldReturn404WhenFetchingNonExistingProduct() {
        Long productId = 1L;
        given(productService.findProductById(productId))
                .willThrow(new ProductNotFoundException(productId));

        webTestClient
                .get()
                .uri("/api/catalog/id/{id}", productId)
                .exchange()
                .expectStatus()
                .isNotFound();
    }

    /** Verifies product creation returns its details, decimal price, and location header. */
    @Test
    void shouldCreateProduct() {
        ProductResponse productResponse =
                new ProductResponse(
                        1L,
                        "code 1",
                        "name 1",
                        "description 1",
                        null,
                        BigDecimal.valueOf(1.00),
                        true);
        given(productService.saveProduct(any(ProductRequest.class)))
                .willReturn(Mono.just(productResponse));

        ProductRequest productRequest =
                new ProductRequest(
                        "code 1", "name 1", "description 1", null, BigDecimal.valueOf(1.00));
        webTestClient
                .post()
                .uri("/api/catalog")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Mono.just(productRequest), ProductRequest.class)
                .exchange()
                .expectStatus()
                .isCreated()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectHeader()
                .exists("Location")
                .expectBody()
                .jsonPath("$.id")
                .isNotEmpty()
                .jsonPath("$.productCode")
                .isEqualTo(productResponse.productCode())
                .jsonPath("$.productName")
                .isEqualTo(productResponse.productName())
                .jsonPath("$.description")
                .isEqualTo(productResponse.description())
                .jsonPath("$.price")
                .isEqualTo(productResponse.price());
    }

    /**
     * Verifies a creation request with missing product fields returns a validation problem
     * response.
     */
    @Test
    void shouldReturn400WhenCreateNewProductWithoutCode() throws Exception {
        ProductDto productDto = new ProductDto(null, null, null, BigDecimal.valueOf(1.00));

        webTestClient
                .post()
                .uri("/api/catalog")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(productDto)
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
        //                .jsonPath("$.instance").isEqualTo("/api/catalog");
    }

    /** Verifies that repeated creation requests return the same product code and string ID. */
    @Test
    void shouldHandleIdempotentProductCreation() {
        ProductResponse existingProductResponse =
                new ProductResponse(
                        1L,
                        "code-123",
                        "Existing Product",
                        "This product already exists",
                        null,
                        BigDecimal.valueOf(19.99),
                        true);
        ProductRequest productRequest =
                new ProductRequest(
                        "code-123",
                        "Existing Product",
                        "This product already exists",
                        null,
                        BigDecimal.valueOf(19.99));

        // Mock the service to return the existing product when trying to save with the same product
        // code
        given(productService.saveProduct(any(ProductRequest.class)))
                .willReturn(Mono.just(existingProductResponse));

        // First request - should create normally
        webTestClient
                .post()
                .uri("/api/catalog")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Mono.just(productRequest), ProductRequest.class)
                .exchange()
                .expectStatus()
                .isCreated()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(existingProductResponse.id().toString())
                .jsonPath("$.productCode")
                .isEqualTo(existingProductResponse.productCode());

        // Second request with same product code - should be idempotent and return the same product
        webTestClient
                .post()
                .uri("/api/catalog")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Mono.just(productRequest), ProductRequest.class)
                .exchange()
                .expectStatus()
                .isCreated() // We're returning 201 Created in both cases for consistency
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(existingProductResponse.id().toString())
                .jsonPath("$.productCode")
                .isEqualTo(existingProductResponse.productCode());
    }

    /**
     * Verifies that updating a product returns the updated details with its ID encoded as a string.
     */
    @Test
    void shouldUpdateProduct() {
        Long productId = 1L;
        ProductRequest productRequest =
                new ProductRequest(
                        "code 1", "Updated name", "description 1", null, BigDecimal.valueOf(1.00));
        ProductResponse productResponse =
                new ProductResponse(
                        productId,
                        "code 1",
                        "Updated name",
                        "description 1",
                        null,
                        BigDecimal.valueOf(1.00),
                        true);
        given(productService.updateProduct(eq(productId), any(ProductRequest.class)))
                .willReturn(Mono.just(productResponse));

        webTestClient
                .put()
                .uri("/api/catalog/{id}", productId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Mono.just(productRequest), ProductRequest.class)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo("1")
                .jsonPath("$.productCode")
                .isEqualTo(productResponse.productCode())
                .jsonPath("$.productName")
                .isEqualTo(productResponse.productName())
                .jsonPath("$.description")
                .isEqualTo(productResponse.description())
                .jsonPath("$.price")
                .isEqualTo(productResponse.price());
    }

    /** Verifies updating an unknown product returns HTTP 404. */
    @Test
    void shouldReturn404WhenUpdatingNonExistingProduct() {
        Long productId = 1L;
        given(productService.updateProduct(eq(productId), any(ProductRequest.class)))
                .willReturn(Mono.error(new ProductNotFoundException(productId)));
        ProductRequest productRequest =
                new ProductRequest(
                        "code 1", "Updated name", "description 1", null, BigDecimal.valueOf(1.00));

        webTestClient
                .put()
                .uri("/api/catalog/{id}", productId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Mono.just(productRequest), ProductRequest.class)
                .exchange()
                .expectStatus()
                .isNotFound();
    }

    /** Verifies that deleting a product returns its details with a string ID. */
    @Test
    void shouldDeleteProduct() {
        Long productId = 1L;
        Product product =
                new Product()
                        .setId(productId)
                        .setProductCode("code 1")
                        .setProductName("Updated name")
                        .setDescription("description 1")
                        .setPrice(BigDecimal.valueOf(1.00));
        ProductResponse productResponse =
                new ProductResponse(
                        1L,
                        "code 1",
                        "Updated name",
                        "description 1",
                        null,
                        BigDecimal.valueOf(1.00),
                        true);
        given(productService.findByIdWithMapping(productId)).willReturn(Mono.just(productResponse));
        given(productService.deleteProductById(product.getId())).willReturn(Mono.empty());

        webTestClient
                .delete()
                .uri("/api/catalog/{id}", product.getId())
                .exchange()
                .expectStatus()
                .isOk()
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
                .isEqualTo(product.getPrice());
    }

    @Test
    void shouldReturn404WhenDeletingNonExistingProduct() {
        Long productId = 1L;
        given(productService.findByIdWithMapping(productId)).willReturn(Mono.empty());

        webTestClient
                .delete()
                .uri("/api/catalog/{id}", productId)
                .exchange()
                .expectStatus()
                .isNotFound();
    }

    /** Verifies that lookup by product code returns product details with a string ID. */
    @Test
    void shouldFindProductByProductCode() {
        String code = "code-xyz";
        ProductResponse productResponse =
                new ProductResponse(
                        42L, code, "Product XYZ", "desc", null, BigDecimal.valueOf(1.00), true);

        given(productService.findProductByProductCode(code, false))
                .willReturn(Mono.just(productResponse));

        webTestClient
                .get()
                .uri("/api/catalog/product-code/{productCode}", code)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(productResponse.id().toString())
                .jsonPath("$.productCode")
                .isEqualTo(productResponse.productCode())
                .jsonPath("$.productName")
                .isEqualTo(productResponse.productName())
                .jsonPath("$.description")
                .isEqualTo(productResponse.description())
                .jsonPath("$.price")
                .isEqualTo(productResponse.price());

        verify(productService).findProductByProductCode(code, false);
    }

    @Test
    void shouldReturn404WhenFetchingNonExistingProductCode() {
        String code = "missing-123";
        given(productService.findProductByProductCode(code, false))
                .willThrow(new ProductNotFoundException(code));

        webTestClient
                .get()
                .uri("/api/catalog/product-code/{productCode}", code)
                .exchange()
                .expectStatus()
                .isNotFound();
    }

    /** Verifies the stock lookup flag is forwarded to the product service. */
    @Test
    void shouldFetchInStockWhenRequested() {
        String code = "code-xyz";
        ProductResponse productResponse =
                new ProductResponse(
                        43L, code, "Product XYZ", "desc", null, BigDecimal.valueOf(1.00), true);

        given(productService.findProductByProductCode(code, true))
                .willReturn(Mono.just(productResponse));

        webTestClient
                .get()
                .uri(uriBuilder ->
                        uriBuilder
                                .path("/api/catalog/product-code/{productCode}")
                                .queryParam("fetchInStock", true)
                                .build(code))
                .exchange()
                .expectStatus()
                .isOk();

        verify(productService).findProductByProductCode(code, true);
    }

    /** Verifies that product lookup accepts the delay parameter and returns a string product ID. */
    @Test
    void shouldRespectDelayParameter() {
        String code = "code-xyz";
        ProductResponse productResponse =
                new ProductResponse(
                        44L, code, "Product XYZ", "desc", null, BigDecimal.valueOf(1.00), true);

        given(productService.findProductByProductCode(code, false))
                .willReturn(Mono.just(productResponse));

        webTestClient
                .get()
                .uri(uriBuilder ->
                        uriBuilder
                                .path("/api/catalog/product-code/{productCode}")
                                .queryParam("delay", 1)
                                .build(code))
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.id")
                .isEqualTo(productResponse.id().toString());
    }

    @Test
    void shouldReturnTrueWhenProductsExist() {
        var codes = List.of("code-1", "code-2");
        given(productService.productExistsByProductCodes(codes)).willReturn(Mono.just(true));

        webTestClient
                .get()
                .uri(uriBuilder ->
                        uriBuilder
                                .path("/api/catalog/exists")
                                .queryParam("productCodes", "code-1", "code-2")
                                .build())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.exists")
                .isEqualTo(true);

        verify(productService).productExistsByProductCodes(codes);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldCheckCommaContainingCodeAsOneValue(boolean exists) {
        var codes = List.of("A,B");
        given(productService.productExistsByProductCodes(codes)).willReturn(Mono.just(exists));

        webTestClient
                .get()
                .uri(uriBuilder ->
                        uriBuilder
                                .path("/api/catalog/exists")
                                .queryParam("productCode", "A,B")
                                .build())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.exists")
                .isEqualTo(exists);

        verify(productService).productExistsByProductCodes(codes);
    }

    @Test
    void shouldReturnFalseWhenProductsDoNotExist() {
        var codes = List.of("missing");
        given(productService.productExistsByProductCodes(codes)).willReturn(Mono.just(false));

        webTestClient
                .get()
                .uri(uriBuilder ->
                        uriBuilder
                                .path("/api/catalog/exists")
                                .queryParam("productCodes", "missing")
                                .build())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.exists")
                .isEqualTo(false);
    }

    @Test
    void shouldHandleEmptyProductCodesParam() {
        given(productService.productExistsByProductCodes(ArgumentMatchers.anyList()))
                .willReturn(Mono.just(false));

        webTestClient
                .get()
                .uri("/api/catalog/exists?productCodes=")
                .exchange()
                .expectStatus()
                .isOk();
    }

    @Test
    void shouldGenerateRandomProductsSuccessfully() {
        given(productGeneratorService.generateAndSaveProducts(any(String.class), isNull()))
                .willReturn(Mono.just(true));

        webTestClient
                .post()
                .uri("/api/catalog/generate")
                .header("Idempotency-Key", "test-batch-123")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.success")
                .isEqualTo(true);
    }

    @Test
    void shouldGenerateRandomProductsWithBatchSize() {
        given(productGeneratorService.generateAndSaveProducts(any(String.class), eq(25)))
                .willReturn(Mono.just(true));

        webTestClient
                .post()
                .uri("/api/catalog/generate?batchSize=25")
                .header("Idempotency-Key", "test-batch-123")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.success")
                .isEqualTo(true);

        verify(productGeneratorService).generateAndSaveProducts("test-batch-123", 25);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 10_001})
    void shouldRejectInvalidGenerationBatchSize(int batchSize) {
        webTestClient
                .post()
                .uri("/api/catalog/generate?batchSize=" + batchSize)
                .header("Idempotency-Key", "test-batch-123")
                .exchange()
                .expectStatus()
                .isBadRequest();

        verifyNoInteractions(productGeneratorService);
    }

    @Test
    void shouldHandleGenerateProductsFailure() {
        given(productGeneratorService.generateAndSaveProducts(any(String.class), isNull()))
                .willReturn(Mono.just(false));

        webTestClient
                .post()
                .uri("/api/catalog/generate")
                .header("Idempotency-Key", "test-batch-123")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.success")
                .isEqualTo(false);
    }

    @Test
    void shouldSearchByTermOnly() {
        ProductCursorResponse cursorPage =
                new ProductCursorResponse(productResponseList, false, null);

        given(productService.searchProductsByTerm("laptop", 10, null))
                .willReturn(Mono.just(cursorPage));

        webTestClient
                .method(HttpMethod.QUERY)
                .uri(uriBuilder ->
                        uriBuilder.path("/api/catalog/search").queryParam("term", "laptop").build())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(ProductCursorResponse.class);

        verify(productService).searchProductsByTerm("laptop", 10, null);
    }

    @Test
    void shouldSearchByPriceRangeOnly() {
        ProductCursorResponse cursorPage =
                new ProductCursorResponse(productResponseList, false, null);

        given(
                        productService.searchProductsByPriceRange(
                                BigDecimal.valueOf(50.0), BigDecimal.valueOf(150.0), 10, null))
                .willReturn(Mono.just(cursorPage));

        webTestClient
                .method(HttpMethod.QUERY)
                .uri(uriBuilder ->
                        uriBuilder
                                .path("/api/catalog/search")
                                .queryParam("minPrice", 50.0)
                                .queryParam("maxPrice", 150.0)
                                .build())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(ProductCursorResponse.class);

        verify(productService)
                .searchProductsByPriceRange(
                        BigDecimal.valueOf(50.0), BigDecimal.valueOf(150.0), 10, null);
    }

    @Test
    void shouldSearchByTermAndPriceRange() {
        ProductCursorResponse cursorPage =
                new ProductCursorResponse(productResponseList, false, null);

        given(
                        productService.searchProductsByTermAndPriceRange(
                                "laptop",
                                BigDecimal.valueOf(50.0),
                                BigDecimal.valueOf(150.0),
                                10,
                                null))
                .willReturn(Mono.just(cursorPage));

        webTestClient
                .method(HttpMethod.QUERY)
                .uri(uriBuilder ->
                        uriBuilder
                                .path("/api/catalog/search")
                                .queryParam("term", "laptop")
                                .queryParam("minPrice", 50.0)
                                .queryParam("maxPrice", 150.0)
                                .build())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(ProductCursorResponse.class);

        verify(productService)
                .searchProductsByTermAndPriceRange(
                        "laptop", BigDecimal.valueOf(50.0), BigDecimal.valueOf(150.0), 10, null);
    }

    @Test
    void shouldReturnAllProductsWhenNoSearchCriteriaProvided() {
        ProductCursorResponse cursorPage =
                new ProductCursorResponse(productResponseList, false, null);

        given(productService.findAllProducts(10, null)).willReturn(Mono.just(cursorPage));

        webTestClient
                .method(HttpMethod.QUERY)
                .uri("/api/catalog/search")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(ProductCursorResponse.class);

        verify(productService).findAllProducts(10, null);
    }

    @Test
    void shouldHandleEmptySearchTermAsNoCriteria() {
        ProductCursorResponse cursorPage =
                new ProductCursorResponse(productResponseList, false, null);

        given(productService.findAllProducts(10, null)).willReturn(Mono.just(cursorPage));

        webTestClient
                .method(HttpMethod.QUERY)
                .uri(uriBuilder ->
                        uriBuilder.path("/api/catalog/search").queryParam("term", "").build())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(ProductCursorResponse.class);

        verify(productService).findAllProducts(10, null);
    }

    @Test
    void shouldSearchWithCustomCursorPagination() {
        ProductCursorResponse cursorPage =
                new ProductCursorResponse(productResponseList, true, "next-token");

        given(productService.searchProductsByTerm("laptop", 5, "prev-token"))
                .willReturn(Mono.just(cursorPage));

        webTestClient
                .method(HttpMethod.QUERY)
                .uri(uriBuilder ->
                        uriBuilder
                                .path("/api/catalog/search")
                                .queryParam("term", "laptop")
                                .queryParam("limit", 5)
                                .queryParam("cursor", "prev-token")
                                .build())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(ProductCursorResponse.class);

        verify(productService).searchProductsByTerm("laptop", 5, "prev-token");
    }

    @Test
    void shouldRejectGetOnSearchEndpoint() {
        webTestClient
                .get()
                .uri(uriBuilder ->
                        uriBuilder.path("/api/catalog/search").queryParam("term", "laptop").build())
                .exchange()
                .expectStatus()
                .isEqualTo(405);
    }
}
