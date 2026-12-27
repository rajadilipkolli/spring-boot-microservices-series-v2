/*
 * Licensed under the MIT License.
 * Copyright (c) 2021-2026 Raja Kolli.
 */

package com.example.catalogservice.model.event;

public record InventoryAvailabilityEvent(
        String tenantId, String productCode, int availableQuantity) {}
