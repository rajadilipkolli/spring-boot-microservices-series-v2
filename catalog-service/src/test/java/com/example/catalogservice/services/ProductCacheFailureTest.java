/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.catalogservice.entities.Product;
import com.example.catalogservice.mapper.ProductMapper;
import com.example.catalogservice.model.request.ProductRequest;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.catalogservice.repositories.ProductCacheGenerationRepository;
import com.example.catalogservice.repositories.ProductRepository;
import com.example.common.dto.PagedResult;
import com.example.common.multitenancy.TenantContext;
import io.hypersistence.tsid.TSID;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.ReactiveRedisOperations;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ProductCacheFailureTest {

    private final ProductRepository repository = mock(ProductRepository.class);
    private final ProductCacheGenerationRepository productCacheGeneration =
            mock(ProductCacheGenerationRepository.class);
    private final ProductMapper mapper = mock(ProductMapper.class);
    private final ProductAvailabilityEnricher enricher = mock(ProductAvailabilityEnricher.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final ReactiveRedisOperations<String, Object> redis = mock();
    private final ReactiveValueOperations<String, Object> values = mock();
    private final AtomicReference<String> generation = new AtomicReference<>("initial");
    private final Map<String, Object> cache = new HashMap<>();
    private final Product product =
            new Product().setId(1L).setProductCode("P001").setProductName("Fresh");
    private ProductService service;

    /** Stubs shared cache storage and database generations for simulated Redis failures. */
    @BeforeEach
    void setUp() {
        service = newService();
        when(productCacheGeneration.findCacheGeneration())
                .thenAnswer(ignored -> Mono.just(generation.get()));
        lenient()
                .when(productCacheGeneration.updateCacheGeneration(anyString()))
                .thenAnswer(invocation ->
                        Mono.fromSupplier(() -> {
                            generation.set(invocation.getArgument(0));
                            return 1;
                        }));
        when(redis.opsForValue()).thenReturn(values);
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
        when(enricher.enrichWithAvailability(any(), any(), any()))
                .thenReturn(
                        Mono.just(
                                new PagedResult<>(
                                        new PageImpl<>(
                                                List.of(
                                                        new ProductResponse(
                                                                1L,
                                                                "P001",
                                                                "Fresh",
                                                                "Description",
                                                                null,
                                                                BigDecimal.TEN,
                                                                false))))));
        when(repository.countByDeletedFalse()).thenReturn(Mono.just(1L));
        when(repository.findAllByDeletedFalse(any(Pageable.class))).thenReturn(Flux.just(product));

        StepVerifier.create(service.findProductById(1L))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Fresh"))
                .verifyComplete();
        StepVerifier.create(service.findProductByProductCode("p001", false))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Fresh"))
                .verifyComplete();
        StepVerifier.create(service.findAllProducts(0, 10, "id", "asc"))
                .assertNext(response -> assertThat(response.data()).hasSize(1))
                .verifyComplete();
    }

    /** Verifies a new cache generation hides stale entries after Redis eviction fails. */
    @Test
    void failedEvictionCannotExposeOldEntriesToAnotherNodeAfterRedisRecovers() {
        service.findProductByProductCode("P001", false).block();
        assertThat(cache).containsKey("v2:default:productCode:p001:initial");
        product.setProductName("Updated");
        when(redis.delete(any(String[].class)))
                .thenReturn(Mono.error(new IllegalStateException("Redis unavailable")));

        // Saving an existing product takes the idempotent path and invalidates its caches.
        StepVerifier.create(
                        service.saveProduct(
                                new ProductRequest(
                                        "P001", "Updated", "Description", null, BigDecimal.TEN)))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Updated"))
                .verifyComplete();

        assertThat(cache).containsKey("v2:default:productCode:p001:initial");
        StepVerifier.create(newService().findProductByProductCode("p001", false))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Updated"))
                .verifyComplete();
    }

    @Test
    void deletingProductOnAnotherNodeInvalidatesPreviouslyCachedHotPage() {
        when(repository.countByDeletedFalse()).thenReturn(Mono.just(1L), Mono.just(0L));
        when(repository.findAllByDeletedFalse(any(Pageable.class)))
                .thenReturn(Flux.just(product), Flux.empty());
        ProductResponse response = mapper.toProductResponse(product);
        when(enricher.enrichWithAvailability(any(), any(), any()))
                .thenReturn(Mono.just(new PagedResult<>(new PageImpl<>(List.of(response)))));
        when(repository.save(product)).thenReturn(Mono.just(product));
        when(outbox.createOutboxEvent(eq("PRODUCT"), eq("P001"), eq("PRODUCT_DELETED"), any()))
                .thenReturn(Mono.empty());
        when(redis.delete(any(String[].class))).thenReturn(Mono.just(0L));

        Mono<PagedResult<ProductResponse>> listing = service.findAllProducts(0, 10, "id", "asc");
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
                "productCode:p001:initial",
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

        assertThat(cache).containsKey("v2:tenant-a:productCode:p001:initial");
        assertThat(cache).doesNotContainKey("v2:tenant-b:productCode:p001:initial");

        StepVerifier.create(
                        service.findProductByProductCode("P001", false)
                                .contextWrite(TenantContext.withReactorContext("tenant-b")))
                .assertNext(response -> assertThat(response.productName()).isEqualTo("Fresh"))
                .verifyComplete();

        assertThat(cache).containsKey("v2:tenant-b:productCode:p001:initial");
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
                enricher,
                null,
                TSID.Factory.builder().withNode(1).build(),
                productCacheGeneration);
    }
}
