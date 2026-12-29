/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.catalogservice.model.response.InventoryResponse;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.common.multitenancy.TenantContext;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class ProductAvailabilityEnricherTest {

    @Mock private InventoryServiceProxy inventoryServiceProxy;
    @Mock private ProductAvailabilityProjection projection;

    @InjectMocks private ProductAvailabilityEnricher enricher;

    private ProductResponse product(long id, String code) {
        return new ProductResponse(
                id,
                code,
                "Name " + code,
                "Desc " + code,
                "https://example.com/" + code + ".png",
                BigDecimal.TEN,
                false);
    }

    @Test
    void enrichWithAvailability_shouldUseProjectionOnFullHitWithoutCallingProxy() {
        ProductResponse p1 = product(1L, "P100");
        ProductResponse p2 = product(2L, "P200");

        when(projection.getAvailabilityBatch("tenant-a", List.of("P100", "P200")))
                .thenReturn(Mono.just(Map.of("P100", 5, "P200", 0)));

        StepVerifier.create(
                        enricher.enrichWithAvailability(List.of(p1, p2))
                                .contextWrite(TenantContext.withReactorContext("tenant-a")))
                .assertNext(list -> {
                    assertThat(list).hasSize(2);
                    assertThat(list.get(0).productCode()).isEqualTo("P100");
                    assertThat(list.get(0).inStock()).isTrue();
                    assertThat(list.get(1).productCode()).isEqualTo("P200");
                    assertThat(list.get(1).inStock()).isFalse();
                })
                .verifyComplete();

        verify(inventoryServiceProxy, never()).getInventoryByProductCodes(anyList());
        verify(projection, never()).updateAvailability(anyString(), anyString(), anyInt());
    }

    @Test
    void enrichWithAvailability_shouldCallProxyOnlyForMissingCodesAndWarmProjection() {
        ProductResponse p1 = product(1L, "P100");
        ProductResponse p2 = product(2L, "P200");

        when(projection.getAvailabilityBatch("tenant-a", List.of("P100", "P200")))
                .thenReturn(Mono.just(Map.of("P100", 3)));
        when(inventoryServiceProxy.getInventoryByProductCodes(List.of("P200")))
                .thenReturn(Flux.just(new InventoryResponse("P200", 7)));
        when(projection.updateAvailability("tenant-a", "P200", 7)).thenReturn(Mono.empty());

        StepVerifier.create(
                        enricher.enrichWithAvailability(List.of(p1, p2))
                                .contextWrite(TenantContext.withReactorContext("tenant-a")))
                .assertNext(list -> {
                    assertThat(list).hasSize(2);
                    assertThat(list.get(0).productCode()).isEqualTo("P100");
                    assertThat(list.get(0).inStock()).isTrue();
                    assertThat(list.get(1).productCode()).isEqualTo("P200");
                    assertThat(list.get(1).inStock()).isTrue();
                })
                .verifyComplete();

        verify(inventoryServiceProxy).getInventoryByProductCodes(eq(List.of("P200")));
        verify(projection).updateAvailability("tenant-a", "P200", 7);
    }

    @Test
    void enrichWithAvailability_shouldCompleteWithInStockFalseOnProxyFailure() {
        ProductResponse p1 = product(1L, "P100");
        ProductResponse p2 = product(2L, "P200");

        when(projection.getAvailabilityBatch("tenant-a", List.of("P100", "P200")))
                .thenReturn(Mono.just(Map.of("P100", 4)));
        when(inventoryServiceProxy.getInventoryByProductCodes(List.of("P200")))
                .thenReturn(Flux.error(new RuntimeException("inventory-service unavailable")));

        StepVerifier.create(
                        enricher.enrichWithAvailability(List.of(p1, p2))
                                .contextWrite(TenantContext.withReactorContext("tenant-a")))
                .assertNext(list -> {
                    assertThat(list).hasSize(2);
                    assertThat(list.get(0).productCode()).isEqualTo("P100");
                    assertThat(list.get(0).inStock()).isTrue();
                    assertThat(list.get(1).productCode()).isEqualTo("P200");
                    assertThat(list.get(1).inStock()).isFalse();
                })
                .verifyComplete();

        verify(inventoryServiceProxy).getInventoryByProductCodes(eq(List.of("P200")));
        verify(projection, never()).updateAvailability(anyString(), anyString(), anyInt());
    }
}
