/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.inventoryservice.inventory.events;

import com.example.common.dto.OrderDto;
import com.example.common.multitenancy.TenantContext;
import org.jspecify.annotations.Nullable;
import org.springframework.modulith.events.Externalized;

/**
 * Externalizable Spring Modulith event representing the outcome of inventory processing for an
 * order, routed to the {@code stock-orders} Kafka topic along with the captured tenant identifier.
 *
 * <p>{@code EventExternalizationConfig} unwraps {@link #order()} as the Kafka payload and attaches
 * {@link #tenantId()} as the {@code X-Tenant-Id} header so downstream Kafka Streams processing
 * receives a flat {@link OrderDto} JSON payload plus the originating tenant context.
 */
@Externalized("stock-orders")
public record InventoryProcessedEvent(OrderDto order, @Nullable String tenantId) {

    /** Creates an event with no explicit tenant identifier. */
    public InventoryProcessedEvent(OrderDto order) {
        this(order, null);
    }

    /** Captures the active {@link TenantContext} identifier alongside the order outcome. */
    public static InventoryProcessedEvent withCurrentTenant(OrderDto order) {
        return new InventoryProcessedEvent(order, TenantContext.getTenantId().orElse(null));
    }
}
