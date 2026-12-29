/*
 * Licensed under the MIT License.
 * Copyright (c) 2021-2026 Raja Kolli.
 */

package com.example.catalogservice.model.event;

public record InventoryAvailabilityEvent(
        String tenantId, String productCode, int availableQuantity, long revision) {

    public InventoryAvailabilityEvent(String tenantId, String productCode, int availableQuantity) {
        this(tenantId, productCode, availableQuantity, 0L);
    }
}
