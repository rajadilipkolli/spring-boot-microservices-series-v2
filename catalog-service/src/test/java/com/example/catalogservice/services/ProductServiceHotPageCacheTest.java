/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.catalogservice.entities.Product;
import com.example.catalogservice.mapper.ProductMapper;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.catalogservice.repositories.ProductRepository;
import io.hypersistence.tsid.TSID;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveRedisOperations;
import org.springframework.data.redis.core.ReactiveSetOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ProductServiceHotPageCacheTest {

    @Test
    void findAllProducts_firstCursorPage_usesAsyncCaffeineCacheOnSecondCall() {
        ProductRepository productRepository = mock(ProductRepository.class);
        ProductMapper productMapper = mock(ProductMapper.class);
        OutboxService outboxService = mock(OutboxService.class);
        @SuppressWarnings("unchecked")
        ReactiveRedisOperations<String, Object> redisOps = mock(ReactiveRedisOperations.class);
        ReactiveStringRedisTemplate generationRedis = mock();
        ReactiveValueOperations<String, String> generationValues = mock();
        ReactiveSetOperations<String, String> pending = mock();
        ProductAvailabilityEnricher enricher = mock(ProductAvailabilityEnricher.class);
        TSID.Factory tsidFactory = TSID.Factory.builder().build();

        ProductService service =
                new ProductService(
                        productRepository,
                        productMapper,
                        outboxService,
                        redisOps,
                        generationRedis,
                        enricher,
                        null,
                        tsidFactory,
                        null);

        Product product =
                new Product()
                        .setId(1L)
                        .setProductCode("P001")
                        .setProductName("Widget")
                        .setPrice(BigDecimal.TEN);
        ProductResponse response =
                new ProductResponse(1L, "P001", "Widget", null, null, BigDecimal.TEN, true);

        when(generationRedis.opsForValue()).thenReturn(generationValues);
        when(generationValues.get("catalog:product:cache:generation")).thenReturn(Mono.just("1"));
        when(generationRedis.opsForSet()).thenReturn(pending);
        when(pending.size("catalog:product:cache:generation:pending")).thenReturn(Mono.just(0L));
        ReactiveValueOperations<String, Object> values = mock();
        when(redisOps.opsForValue()).thenReturn(values);
        when(values.get("v3:default:products:cursor:10:first:1")).thenReturn(Mono.empty());
        when(values.set(eq("v3:default:products:cursor:10:first:1"), any(), any(Duration.class)))
                .thenReturn(Mono.just(true));
        when(productRepository.findFirstActiveCursorPage(11)).thenReturn(Flux.just(product));
        when(productMapper.toProductResponse(product)).thenReturn(response);
        when(enricher.enrichWithAvailability(anyList())).thenReturn(Mono.just(List.of(response)));

        StepVerifier.create(service.findAllProducts(10, null))
                .assertNext(page -> assertThat(page.data()).hasSize(1))
                .verifyComplete();

        StepVerifier.create(service.findAllProducts(10, null))
                .assertNext(page -> assertThat(page.data()).hasSize(1))
                .verifyComplete();

        verify(productRepository, times(1)).findFirstActiveCursorPage(11);
    }
}
