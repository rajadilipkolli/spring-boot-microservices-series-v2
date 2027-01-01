/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.catalogservice.entities.Product;
import com.example.catalogservice.mapper.ProductMapper;
import com.example.catalogservice.model.request.ProductRequest;
import com.example.catalogservice.model.response.ProductCursorResponse;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.catalogservice.repositories.ProductRepository;
import com.example.common.multitenancy.TenantContext;
import io.hypersistence.tsid.TSID;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveRedisOperations;
import org.springframework.data.redis.core.ReactiveSetOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ProductCacheFailureTest {

    private final ProductRepository repository = mock(ProductRepository.class);
    private final ProductMapper mapper = mock(ProductMapper.class);
    private final ProductAvailabilityEnricher enricher = mock(ProductAvailabilityEnricher.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final ReactiveRedisOperations<String, Object> redis = mock();
    private final ReactiveValueOperations<String, Object> values = mock();
    private final ReactiveStringRedisTemplate generationRedis = mock();
    private final ReactiveValueOperations<String, String> generationValues = mock();
    private final ReactiveSetOperations<String, String> pending = mock();
    private long generation;
    private final Map<String, Object> cache = new HashMap<>();
    private final Product product =
            new Product().setId(1L).setProductCode("P001").setProductName("Fresh");
    private ProductService service;

    @BeforeEach
    void setUp() {
        service = newService();
        when(redis.opsForValue()).thenReturn(values);
        when(generationRedis.opsForValue()).thenReturn(generationValues);
        when(generationRedis.opsForSet()).thenReturn(pending);
        when(pending.size(anyString())).thenReturn(Mono.just(0L));
        when(generationValues.get("catalog:product:cache:generation"))
                .thenReturn(Mono.fromSupplier(() -> Long.toString(generation)));
        when(generationValues.increment("catalog:product:cache:generation"))
                .thenReturn(Mono.fromSupplier(() -> ++generation));
        when(values.get(anyString()))
                .thenAnswer(invocation -> Mono.justOrEmpty(cache.get(invocation.getArgument(0))));
        when(values.set(anyString(), any(), any(Duration.class)))
                .thenAnswer(invocation -> {
                    cache.put(invocation.getArgument(0), invocation.getArgument(1));
                    return Mono.just(true);
                });
        lenient().when(repository.findByIdAndDeletedFalse(1L)).thenReturn(Mono.just(product));
        lenient()
                .when(repository.findByProductCodeAllIgnoreCaseAndDeletedFalse(anyString()))
                .thenReturn(Mono.just(product));
        when(mapper.toProductResponse(product))
                .thenAnswer(ignored ->
                        new ProductResponse(
                                1L,
                                "P001",
                                product.getProductName(),
                                "Description",
                                null,
                                BigDecimal.TEN,
                                false));
    }

    @Test
    void redisReadAndWriteFailuresDoNotHideDatabaseResults() {
        when(values.get(anyString()))
                .thenReturn(Mono.error(new IllegalStateException("Redis unavailable")));
        when(values.set(anyString(), any(), any(Duration.class)))
                .thenReturn(Mono.error(new IllegalStateException("Redis unavailable")));
        when(enricher.enrichWithAvailability(any(ProductResponse.class)))
                .thenReturn(
                        Mono.just(
                                new ProductResponse(
                                        1L,
                                        "P001",
                                        "Fresh",
                                        "Description",
                                        null,
                                        BigDecimal.TEN,
                                        false)));
        when(enricher.enrichWithAvailability(anyList()))
                .thenReturn(
                        Mono.just(
                                List.of(
                                        new ProductResponse(
                                                1L,
                                                "P001",
                                                "Fresh",
                                                "Description",
                                                null,
                                                BigDecimal.TEN,
                                                false))));
        when(repository.findFirstActiveCursorPage(11)).thenReturn(Flux.just(product));

        StepVerifier.create(service.findProductById(1L))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Fresh"))
                .verifyComplete();
        StepVerifier.create(service.findProductByProductCode("p001", false))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Fresh"))
                .verifyComplete();
        StepVerifier.create(service.findAllProducts(10, null))
                .assertNext(response -> assertThat(response.data()).hasSize(1))
                .verifyComplete();
    }

    @Test
    void generationReadFailureBypassesPreviouslyCachedResponse() {
        service.findProductByProductCode("P001", false).block();
        product.setProductName("Updated");
        when(generationValues.get("catalog:product:cache:generation"))
                .thenReturn(Mono.error(new IllegalStateException("Redis unavailable")));

        StepVerifier.create(service.findProductByProductCode("P001", false))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Updated"))
                .verifyComplete();
    }

    @Test
    void failedEvictionCannotExposeOldEntriesToAnotherNodeAfterRedisRecovers() {
        service.findProductByProductCode("P001", false).block();
        assertThat(cache).containsKey("v3:default:productCode:p001:0");
        product.setProductName("Updated");
        when(redis.delete(any(String[].class)))
                .thenReturn(Mono.error(new IllegalStateException("Redis unavailable")));

        StepVerifier.create(
                        service.saveProduct(
                                new ProductRequest(
                                        "P001", "Updated", "Description", null, BigDecimal.TEN)))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Updated"))
                .verifyComplete();

        assertThat(cache).containsKey("v3:default:productCode:p001:0");
        StepVerifier.create(newService().findProductByProductCode("p001", false))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Updated"))
                .verifyComplete();
    }

    @Test
    void deletingProductOnAnotherNodeInvalidatesPreviouslyCachedHotPage() {
        when(repository.findFirstActiveCursorPage(11)).thenReturn(Flux.just(product), Flux.empty());
        ProductResponse response = mapper.toProductResponse(product);
        when(enricher.enrichWithAvailability(anyList())).thenReturn(Mono.just(List.of(response)));
        when(repository.save(product)).thenReturn(Mono.just(product));
        when(outbox.createOutboxEvent(eq("PRODUCT"), eq("P001"), eq("PRODUCT_DELETED"), any()))
                .thenReturn(Mono.empty());
        when(redis.delete(any(String[].class))).thenReturn(Mono.just(0L));

        Mono<ProductCursorResponse> listing = service.findAllProducts(10, null);
        StepVerifier.create(listing)
                .assertNext(page -> assertThat(page.data()).hasSize(1))
                .verifyComplete();
        StepVerifier.create(newService().deleteProductById(1L)).verifyComplete();
        StepVerifier.create(listing)
                .assertNext(page -> assertThat(page.data()).isEmpty())
                .verifyComplete();
    }

    @Test
    void cachesAreScopedByTenantAndIgnoreLegacyUntaggedEntries() {
        cache.put(
                "productCode:p001:0",
                new ProductResponse(
                        999L,
                        "P001",
                        "LegacyUntagged",
                        "Description",
                        null,
                        BigDecimal.TEN,
                        false));

        StepVerifier.create(
                        service.findProductByProductCode("P001", false)
                                .contextWrite(TenantContext.withReactorContext("tenant-a")))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Fresh"))
                .verifyComplete();

        assertThat(cache).containsKey("v3:tenant-a:productCode:p001:0");
        assertThat(cache).doesNotContainKey("v3:tenant-b:productCode:p001:0");

        StepVerifier.create(
                        service.findProductByProductCode("P001", false)
                                .contextWrite(TenantContext.withReactorContext("tenant-b")))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Fresh"))
                .verifyComplete();

        assertThat(cache).containsKey("v3:tenant-b:productCode:p001:0");
    }

    @Test
    void databaseErrorsAreNotSwallowedAsCacheFailures() {
        when(repository.findByProductCodeAllIgnoreCaseAndDeletedFalse("P001"))
                .thenReturn(Mono.error(new IllegalArgumentException("database failure")));
        StepVerifier.create(service.findProductByProductCode("P001", false))
                .expectErrorMessage("database failure")
                .verify();
    }

    private ProductService newService() {
        return new ProductService(
                repository,
                mapper,
                outbox,
                redis,
                generationRedis,
                enricher,
                null,
                TSID.Factory.builder().withNode(1).build(),
                null);
    }
}
