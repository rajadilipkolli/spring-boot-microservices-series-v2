/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.config;

import com.example.catalogservice.model.event.InventoryAvailabilityEvent;
import com.example.catalogservice.model.response.InventoryResponse;
import com.example.catalogservice.model.response.ProductCursorResponse;
import com.example.catalogservice.model.response.ProductResponse;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;

public class CatalogServiceRuntimeHints implements RuntimeHintsRegistrar {

    /**
     * Registers reflection access to declared constructors, methods, and fields of product and
     * inventory responses.
     *
     * @param hints the runtime hints to extend
     * @param classLoader unused
     */
    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        hints.reflection()
                .registerType(
                        ProductResponse.class,
                        MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                        MemberCategory.INVOKE_DECLARED_METHODS,
                        MemberCategory.ACCESS_DECLARED_FIELDS)
                .registerType(
                        InventoryResponse.class,
                        MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                        MemberCategory.INVOKE_DECLARED_METHODS,
                        MemberCategory.ACCESS_DECLARED_FIELDS)
                .registerType(
                        InventoryAvailabilityEvent.class,
                        MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                        MemberCategory.INVOKE_DECLARED_METHODS,
                        MemberCategory.ACCESS_DECLARED_FIELDS)
                .registerType(
                        ProductCursorResponse.class,
                        MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                        MemberCategory.INVOKE_DECLARED_METHODS,
                        MemberCategory.ACCESS_DECLARED_FIELDS);
    }
}
