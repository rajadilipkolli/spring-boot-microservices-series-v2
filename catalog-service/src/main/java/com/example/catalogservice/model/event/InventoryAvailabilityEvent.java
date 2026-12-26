/***
<p>
    Licensed under MIT License Copyright (c) 2021-2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.model.event;

public record InventoryAvailabilityEvent(
        String tenantId, String productCode, int availableQuantity) {}
