/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.model;

import com.example.common.dto.OrderDto;
import com.example.common.multitenancy.TenantContext;
import org.jspecify.annotations.Nullable;

/**
 * Internal outbox payload pairing an externalized {@link OrderDto} with the tenant identifier
 * captured when the order event was recorded.
 *
 * @param order order payload to publish to Kafka
 * @param tenantId tenant identifier to attach as the Kafka tenant header, or {@code null}
 */
public record OrderOutboxEvent(OrderDto order, @Nullable String tenantId) {

    /** Creates an outbox event with no explicit tenant identifier. */
    public OrderOutboxEvent(OrderDto order) {
        this(order, null);
    }

    /**
     * Captures the order's persisted tenant identifier, falling back to the active {@link
     * TenantContext} when the entity has no tenant assigned yet.
     */
    public static OrderOutboxEvent of(OrderDto order, @Nullable String entityTenantId) {
        String resolvedTenant =
                (entityTenantId != null && !entityTenantId.isBlank())
                        ? entityTenantId
                        : TenantContext.getTenantId().orElse(null);
        return new OrderOutboxEvent(order, resolvedTenant);
    }
}
