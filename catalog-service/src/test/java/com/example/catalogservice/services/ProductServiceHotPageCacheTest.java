/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.catalogservice.entities.Product;
import com.example.catalogservice.mapper.ProductMapper;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.catalogservice.repositories.ProductCacheGenerationRepository;
import com.example.catalogservice.repositories.ProductRepository;
import com.example.common.dto.PagedResult;
import io.hypersistence.tsid.TSID;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.ReactiveRedisOperations;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ProductServiceHotPageCacheTest {

    @Test
    void findAllProducts_pageZero_usesAsyncCaffeineCacheOnSecondCall() {
        ProductRepository productRepository = mock(ProductRepository.class);
        ProductMapper productMapper = mock(ProductMapper.class);
        OutboxService outboxService = mock(OutboxService.class);
        @SuppressWarnings("unchecked")
        ReactiveRedisOperations<String, Object> redisOps = mock(ReactiveRedisOperations.class);
        ProductAvailabilityEnricher enricher = mock(ProductAvailabilityEnricher.class);
        TSID.Factory tsidFactory = TSID.Factory.builder().build();
        ProductCacheGenerationRepository cacheGenRepo =
                mock(ProductCacheGenerationRepository.class);

        ProductService service =
                new ProductService(
                        productRepository,
                        productMapper,
                        outboxService,
                        redisOps,
                        enricher,
                        null,
                        tsidFactory,
                        cacheGenRepo);

        Product product =
                new Product()
                        .setId(1L)
                        .setProductCode("P001")
                        .setProductName("Widget")
                        .setPrice(BigDecimal.TEN);
        ProductResponse response =
                new ProductResponse(1L, "P001", "Widget", null, null, BigDecimal.TEN, true);
        PagedResult<ProductResponse> expectedPage =
                new PagedResult<>(new PageImpl<>(List.of(response)));

        when(cacheGenRepo.findCacheGeneration()).thenReturn(Mono.just("gen-1"));
        when(redisOps.opsForValue()).thenReturn(null);
        when(productRepository.countByDeletedFalse()).thenReturn(Mono.just(1L));
        when(productRepository.findAllByDeletedFalse(any(Pageable.class)))
                .thenReturn(Flux.just(product));
        when(productMapper.toProductResponse(product)).thenReturn(response);
        when(enricher.enrichWithAvailability(any(), any(), any()))
                .thenReturn(Mono.just(expectedPage));

        StepVerifier.create(service.findAllProducts(0, 10, "id", "asc"))
                .assertNext(page -> assertThat(page.data()).hasSize(1))
                .verifyComplete();

        StepVerifier.create(service.findAllProducts(0, 10, "id", "asc"))
                .assertNext(page -> assertThat(page.data()).hasSize(1))
                .verifyComplete();

        verify(productRepository, times(1)).countByDeletedFalse();
    }
}
