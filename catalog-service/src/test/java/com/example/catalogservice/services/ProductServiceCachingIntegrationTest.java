/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

import com.example.catalogservice.common.AbstractIntegrationTest;
import com.example.catalogservice.entities.Product;
import com.example.catalogservice.exception.ProductNotFoundException;
import com.example.catalogservice.model.request.ProductRequest;
import com.example.catalogservice.model.response.InventoryResponse;
import com.example.catalogservice.model.response.ProductResponse;
import io.hypersistence.tsid.TSID;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;

class ProductServiceCachingIntegrationTest extends AbstractIntegrationTest {

    @Autowired private CacheManager cacheManager;

    @Autowired private ProductGeneratorService productGeneratorService;

    @Autowired private ReactiveTransactionManager transactionManager;

    @MockitoBean private InventoryServiceProxy inventoryServiceProxy;

    /** Clears Redis and seeds a deterministic product for cache integration tests. */
    @BeforeEach
    void setUp() {
        redisOps.execute(connection -> connection.serverCommands().flushAll()).blockFirst();
        seedCacheGeneration().block();
        productRepository.deleteByProductCodeAllIgnoreCase("P001").block();
        productRepository.deleteByProductCodeAllIgnoreCase("RENAMED").block();
        productRepository
                .save(
                        new Product()
                                .setId(TSID.fast().toLong())
                                .setNew(true)
                                .setProductCode("P001")
                                .setProductName("Cache test product")
                                .setDescription("Deterministic fixture")
                                .setPrice(BigDecimal.TEN))
                .block();
        when(inventoryServiceProxy.getInventoryByProductCodes(anyList())).thenReturn(Flux.empty());
    }

    @Test
    void testFindAllProductsIsCached() {
        StepVerifier.create(productService.findAllProducts(10, null))
                .consumeNextWith(result -> assertThat(result.data()).isNotEmpty())
                .verifyComplete();

        StepVerifier.create(redisOps.hasKey(cacheKey("products:cursor:10:first")))
                .expectNext(true)
                .verifyComplete();
        assertThat(redisOps.getExpire(cacheKey("products:cursor:10:first")).block())
                .isPositive()
                .isLessThanOrEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void springProductsCacheHasConfiguredRedisExpiration() {
        cacheManager.getCache("products").put("ttl-test", "value");
        assertThat(redisOps.getExpire("products::ttl-test").block())
                .isBetween(Duration.ofMinutes(9), Duration.ofMinutes(10));
    }

    /**
     * Verifies case-insensitive cache hits and invalidation of the old code after a product rename.
     */
    @Test
    void testFindProductByCodeIsCachedAndServedFromCache() {
        ProductResponse initialResponse =
                productService.findProductByProductCode("P001", false).block();
        assertThat(initialResponse).isNotNull();
        String expectedCacheKey = cacheKey("productCode:p001");
        assertThat(redisOps.hasKey(expectedCacheKey).block()).isTrue();

        Product productInDb =
                productRepository.findByProductCodeAllIgnoreCaseAndDeletedFalse("P001").block();
        productInDb.setProductName("Bypassed Name Update");
        productInDb = productRepository.save(productInDb).block();

        StepVerifier.create(productService.findProductByProductCode("p001", false))
                .consumeNextWith(response ->
                        assertThat(response.productName()).isEqualTo(initialResponse.productName()))
                .verifyComplete();

        productService
                .updateProduct(
                        new ProductRequest(
                                "RENAMED",
                                "Proper Update Name",
                                "Updated",
                                null,
                                BigDecimal.valueOf(20)),
                        productInDb)
                .block();
        assertThat(redisOps.hasKey(expectedCacheKey).block()).isFalse();
        StepVerifier.create(productService.findProductByProductCode("renamed", false))
                .consumeNextWith(response ->
                        assertThat(response.productName()).isEqualTo("Proper Update Name"))
                .verifyComplete();
        StepVerifier.create(productService.findProductByProductCode("P001", false))
                .expectError(ProductNotFoundException.class)
                .verify();
    }

    /** Verifies product cache expiry and page generation changes after product mutations. */
    @Test
    void idCacheExpiresAndMutationsChangePageGeneration() {
        Product product =
                productRepository.findByProductCodeAllIgnoreCaseAndDeletedFalse("P001").block();
        when(inventoryServiceProxy.getInventoryByProductCode("P001"))
                .thenReturn(Mono.just(new InventoryResponse("P001", 5)));
        productService.findProductById(product.getId()).block();
        assertThat(redisOps.getExpire(cacheKey("product:" + product.getId())).block())
                .isPositive()
                .isLessThanOrEqualTo(Duration.ofMinutes(5));

        productService.findAllProducts(10, null).block();
        String beforeUpdate = cacheKey("products:cursor:10:first");
        productService
                .updateProduct(
                        new ProductRequest(
                                "P001", "Updated name", "Updated", null, BigDecimal.valueOf(20)),
                        product)
                .block();
        assertThat(cacheKey("products:cursor:10:first")).isNotEqualTo(beforeUpdate);

        String beforeDelete = currentCacheGeneration();
        productService.deleteProductById(product.getId()).block();
        assertThat(currentCacheGeneration()).isNotEqualTo(beforeDelete);

        String beforeSave = currentCacheGeneration();
        productService
                .saveProduct(
                        new ProductRequest(
                                "P002", "Created", "Created", null, BigDecimal.valueOf(20)))
                .block();
        assertThat(currentCacheGeneration()).isNotEqualTo(beforeSave);
        productRepository.deleteByProductCodeAllIgnoreCase("P002").block();

        String beforeGenerate = currentCacheGeneration();
        productGeneratorService.generateAndSaveProducts("cache-test", 1).block();
        assertThat(currentCacheGeneration()).isNotEqualTo(beforeGenerate);
        String generatedCode =
                productGeneratorService
                        .generateProducts("cache-test", 1)
                        .blockFirst()
                        .productCode();
        productRepository.deleteByProductCodeAllIgnoreCase(generatedCode).block();
    }

    @Test
    void pageReadDuringUpdateCannotPopulateNewGenerationBeforeCommit() throws Exception {
        Product product =
                productRepository.findByProductCodeAllIgnoreCaseAndDeletedFalse("P001").block();
        String originalName = product.getProductName();
        String previousGeneration = currentCacheGeneration();
        Sinks.One<Void> updated = Sinks.one();
        Sinks.One<Void> release = Sinks.one();
        var transaction =
                TransactionalOperator.create(transactionManager)
                        .transactional(
                                productService
                                        .updateProduct(
                                                product.getId(),
                                                new ProductRequest(
                                                        "P001",
                                                        "Committed name",
                                                        "Updated",
                                                        null,
                                                        BigDecimal.TEN))
                                        .doOnNext(ignored -> updated.tryEmitEmpty())
                                        .then(release.asMono()))
                        .toFuture();

        try {
            updated.asMono().block(Duration.ofSeconds(10));
            assertThat(currentCacheGeneration()).isNotEqualTo(previousGeneration);
            assertThat(productService.findAllProducts(10, null).block().data())
                    .anySatisfy(
                            response -> assertThat(response.productName()).isEqualTo(originalName));
            assertThat(redisOps.hasKey(cacheKey("products:cursor:10:first")).block()).isFalse();
        } finally {
            release.tryEmitEmpty();
        }
        transaction.get(10, TimeUnit.SECONDS);
        assertThat(productService.findAllProducts(10, null).block().data())
                .anySatisfy(
                        response -> assertThat(response.productName()).isEqualTo("Committed name"));
    }

    @Test
    void generationIncrementFailureRollsBackProductUpdate() {
        Product product =
                productRepository.findByProductCodeAllIgnoreCaseAndDeletedFalse("P001").block();
        String previousGeneration = currentCacheGeneration();
        generationRedis.opsForValue().set("catalog:product:cache:generation", "invalid").block();
        try {
            StepVerifier.create(
                            productService.updateProduct(
                                    product.getId(),
                                    new ProductRequest(
                                            "P001",
                                            "Uncommitted name",
                                            "Updated",
                                            null,
                                            BigDecimal.TEN)))
                    .expectError(DataAccessException.class)
                    .verify(Duration.ofSeconds(10));
        } finally {
            generationRedis
                    .opsForValue()
                    .set("catalog:product:cache:generation", previousGeneration)
                    .block();
        }
        assertThat(
                        productRepository
                                .findByIdAndDeletedFalse(product.getId())
                                .block()
                                .getProductName())
                .isEqualTo(product.getProductName());
        assertThat(
                        generationRedis
                                .opsForSet()
                                .size("catalog:product:cache:generation:pending")
                                .block())
                .isZero();
    }

    private String currentCacheGeneration() {
        return generationRedis
                .opsForValue()
                .get("catalog:product:cache:generation")
                .defaultIfEmpty("0")
                .block();
    }

    private String cacheKey(String key) {
        return "v3:default:" + key + ":" + currentCacheGeneration();
    }
}
