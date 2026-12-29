/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.catalogservice.model.event.InventoryAvailabilityEvent;
import com.example.common.multitenancy.TenantProperties;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import reactor.core.publisher.Mono;

@ExtendWith(MockitoExtension.class)
class InventoryAvailabilityConsumerTest {

    @Mock private ProductAvailabilityProjection projection;

    @Test
    void shouldApplyAvailabilityEventBeforeReturning() {
        InventoryAvailabilityConsumer config = new InventoryAvailabilityConsumer();
        TenantProperties tenantProperties = new TenantProperties();
        Consumer<Message<InventoryAvailabilityEvent>> consumer =
                config.inventoryAvailabilityConsumer(projection, tenantProperties);

        when(projection.applyEventAvailability("tenant-a", "P100", 12, 3L))
                .thenReturn(Mono.just(true));

        Message<InventoryAvailabilityEvent> message =
                MessageBuilder.withPayload(
                                new InventoryAvailabilityEvent("tenant-a", "P100", 12, 3L))
                        .setHeader(
                                tenantProperties.getHeaderName(),
                                "tenant-a".getBytes(StandardCharsets.UTF_8))
                        .build();

        consumer.accept(message);

        verify(projection).applyEventAvailability("tenant-a", "P100", 12, 3L);
    }

    @Test
    void shouldRejectTenantMismatch() {
        InventoryAvailabilityConsumer config = new InventoryAvailabilityConsumer();
        TenantProperties tenantProperties = new TenantProperties();
        Consumer<Message<InventoryAvailabilityEvent>> consumer =
                config.inventoryAvailabilityConsumer(projection, tenantProperties);

        Message<InventoryAvailabilityEvent> message =
                MessageBuilder.withPayload(
                                new InventoryAvailabilityEvent("tenant-a", "P100", 12, 1L))
                        .setHeader(
                                tenantProperties.getHeaderName(),
                                "tenant-b".getBytes(StandardCharsets.UTF_8))
                        .build();

        assertThatThrownBy(() -> consumer.accept(message))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Tenant mismatch");
        verifyNoInteractions(projection);
    }

    @Test
    void shouldPropagateRedisFailureForRetryAndDlq() {
        InventoryAvailabilityConsumer config = new InventoryAvailabilityConsumer();
        TenantProperties tenantProperties = new TenantProperties();
        Consumer<Message<InventoryAvailabilityEvent>> consumer =
                config.inventoryAvailabilityConsumer(projection, tenantProperties);

        when(projection.applyEventAvailability("tenant-a", "P100", 5, 2L))
                .thenReturn(Mono.error(new IllegalStateException("Redis down")));

        Message<InventoryAvailabilityEvent> message =
                MessageBuilder.withPayload(
                                new InventoryAvailabilityEvent("tenant-a", "P100", 5, 2L))
                        .build();

        assertThatThrownBy(() -> consumer.accept(message))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Redis down");
    }
}
