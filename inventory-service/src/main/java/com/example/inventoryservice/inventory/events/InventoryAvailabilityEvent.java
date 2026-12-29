/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.inventoryservice.inventory.events;

import org.springframework.modulith.events.Externalized;

/**
 * Externalizable Spring Modulith event representing a committed availability snapshot for an
 * inventory row, routed to the {@code inventory-availability} Kafka topic as flat JSON keyed by
 * {@code tenantId:productCode} with a matching {@code X-Tenant-Id} header.
 */
@Externalized("inventory-availability")
public record InventoryAvailabilityEvent(
        String tenantId, String productCode, int availableQuantity, long revision) {}
