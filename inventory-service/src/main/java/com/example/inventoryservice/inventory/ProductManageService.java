/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.inventoryservice.inventory;

import com.example.common.dto.ProductDto;

public interface ProductManageService {
    /**
     * Creates inventory for the product code if absent, tolerating duplicate creation events.
     *
     * @param productDto product whose code identifies the inventory record
     */
    void manage(ProductDto productDto);
}
