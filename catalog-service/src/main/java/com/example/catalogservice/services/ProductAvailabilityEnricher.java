/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import com.example.catalogservice.config.ApplicationProperties;
import com.example.catalogservice.exception.CustomResponseStatusException;
import com.example.catalogservice.model.response.InventoryResponse;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.common.multitenancy.TenantContext;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

/**
 * Dedicated service component responsible for enriching product responses with stock availability
 * from {@link ProductAvailabilityProjection}, optionally falling back to inventory-service on cache
 * misses when {@code projectionOnly} is false.
 */
@Component
public class ProductAvailabilityEnricher {

    private static final Logger log = LoggerFactory.getLogger(ProductAvailabilityEnricher.class);
    private static final String DEFAULT_TENANT_ID = "default";

    private final InventoryServiceProxy inventoryServiceProxy;
    private final ProductAvailabilityProjection projection;
    private final boolean projectionOnly;

    public ProductAvailabilityEnricher(
            InventoryServiceProxy inventoryServiceProxy, ProductAvailabilityProjection projection) {
        this(inventoryServiceProxy, projection, null);
    }

    @Autowired
    public ProductAvailabilityEnricher(
            InventoryServiceProxy inventoryServiceProxy,
            ProductAvailabilityProjection projection,
            @Nullable ApplicationProperties applicationProperties) {
        this.inventoryServiceProxy = inventoryServiceProxy;
        this.projection = projection;
        this.projectionOnly =
                applicationProperties != null
                        && applicationProperties.availability().isProjectionOnly();
    }

    /**
     * Sets stock availability on a list of products from positive inventory quantities, checking
     * the projection first and only querying inventory-service for missing product codes when
     * {@code projectionOnly} is false. On inventory-service errors, missing codes degrade to out of
     * stock ({@code inStock = false}).
     *
     * @param productResponseList products to enrich, preserving their order
     * @return list of products with updated {@code inStock} flags
     */
    public Mono<List<ProductResponse>> enrichWithAvailability(
            List<ProductResponse> productResponseList) {
        if (productResponseList.isEmpty()) {
            return Mono.just(Collections.emptyList());
        }
        return Mono.deferContextual(context -> {
            String tenantId = resolveTenant(context);
            List<String> productCodes =
                    productResponseList.stream().map(ProductResponse::productCode).toList();

            Mono<Map<String, Integer>> batchMono =
                    projectionOnly
                            ? projection.getAvailabilityBatch(tenantId, productCodes, true)
                            : projection.getAvailabilityBatch(tenantId, productCodes);

            return batchMono
                    .defaultIfEmpty(Collections.emptyMap())
                    .flatMap(cachedMap -> {
                        Map<String, Integer> availabilityMap = new HashMap<>(cachedMap);
                        if (projectionOnly) {
                            return Mono.just(availabilityMap);
                        }
                        List<String> missingCodes =
                                productCodes.stream()
                                        .filter(code -> !availabilityMap.containsKey(code))
                                        .toList();

                        if (missingCodes.isEmpty()) {
                            return Mono.just(availabilityMap);
                        }

                        return inventoryServiceProxy
                                .getInventoryByProductCodes(missingCodes)
                                .collectMap(
                                        InventoryResponse::productCode,
                                        InventoryResponse::availableQuantity)
                                .flatMap(fetchedMap ->
                                        Flux.fromIterable(fetchedMap.entrySet())
                                                .filter(entry -> entry.getValue() > 0)
                                                .flatMap(entry ->
                                                        projection.updateAvailability(
                                                                tenantId,
                                                                entry.getKey(),
                                                                entry.getValue()))
                                                .then(
                                                        Mono.fromSupplier(() -> {
                                                            availabilityMap.putAll(fetchedMap);
                                                            return availabilityMap;
                                                        })))
                                .onErrorResume(ex -> {
                                    log.warn(
                                            "Failed to fetch inventory for missing product codes {} (tenant={}); degrading to out of stock",
                                            missingCodes,
                                            tenantId,
                                            ex);
                                    missingCodes.forEach(
                                            code -> availabilityMap.putIfAbsent(code, 0));
                                    return Mono.just(availabilityMap);
                                });
                    })
                    .map(inventoriesMap ->
                            productResponseList.stream()
                                    .map(product ->
                                            product.withInStock(
                                                    inventoriesMap.getOrDefault(
                                                                    product.productCode(), 0)
                                                            > 0))
                                    .toList());
        });
    }

    /**
     * Sets a product's stock availability from a positive inventory quantity, checking the
     * projection first and falling back to inventory-service on a miss. On error or empty response,
     * degrades to {@code inStock = false}. An open inventory circuit still returns HTTP 503 on a
     * projection miss.
     *
     * @param productResponse product response to enrich
     * @return the product with its updated {@code inStock} flag
     */
    public Mono<ProductResponse> enrichWithAvailability(ProductResponse productResponse) {
        return Mono.deferContextual(
                context -> enrichWithAvailability(productResponse, resolveTenant(context)));
    }

    private Mono<ProductResponse> enrichWithAvailability(
            ProductResponse productResponse, String tenantId) {
        String productCode = productResponse.productCode();

        return projection
                .getAvailability(tenantId, productCode)
                .map(quantity -> productResponse.withInStock(quantity > 0))
                .switchIfEmpty(
                        Mono.defer(() ->
                                inventoryServiceProxy
                                        .getInventoryByProductCode(productCode)
                                        .flatMap(inventory -> {
                                            int quantity = inventory.availableQuantity();
                                            if (quantity <= 0) {
                                                return Mono.just(
                                                        productResponse.withInStock(false));
                                            }
                                            return projection
                                                    .updateAvailability(
                                                            tenantId, productCode, quantity)
                                                    .thenReturn(productResponse.withInStock(true));
                                        })
                                        .defaultIfEmpty(productResponse.withInStock(false))
                                        .onErrorResume(
                                                ex ->
                                                        !(ex
                                                                instanceof
                                                                CustomResponseStatusException),
                                                ex -> {
                                                    log.warn(
                                                            "Failed to fetch inventory for product code {} (tenant={}); degrading to out of stock",
                                                            productCode,
                                                            tenantId,
                                                            ex);
                                                    return Mono.just(
                                                            productResponse.withInStock(false));
                                                })));
    }

    private static String resolveTenant(ContextView context) {
        return TenantContext.getFromReactorContext(context)
                .or(TenantContext::getTenantId)
                .orElse(DEFAULT_TENANT_ID);
    }
}
