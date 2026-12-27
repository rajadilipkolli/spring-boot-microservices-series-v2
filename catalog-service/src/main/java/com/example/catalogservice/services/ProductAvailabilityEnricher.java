/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import com.example.catalogservice.exception.CustomResponseStatusException;
import com.example.catalogservice.model.response.InventoryResponse;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.common.dto.PagedResult;
import com.example.common.multitenancy.TenantContext;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

/**
 * Dedicated service component responsible for enriching product responses with stock availability
 * from {@link ProductAvailabilityProjection}, falling back to inventory-service on cache misses.
 */
@Component
public class ProductAvailabilityEnricher {

    private static final Logger log = LoggerFactory.getLogger(ProductAvailabilityEnricher.class);
    private static final String DEFAULT_TENANT_ID = "default";

    private final InventoryServiceProxy inventoryServiceProxy;
    private final ProductAvailabilityProjection projection;

    public ProductAvailabilityEnricher(
            InventoryServiceProxy inventoryServiceProxy, ProductAvailabilityProjection projection) {
        this.inventoryServiceProxy = inventoryServiceProxy;
        this.projection = projection;
    }

    /**
     * Sets stock availability from positive inventory quantities, checking the projection first and
     * only querying inventory-service for missing product codes. An empty product stream yields an
     * empty page with total zero without querying inventory. On inventory-service errors, missing
     * codes degrade to out of stock ({@code inStock = false}).
     *
     * @param productResponseFlux products to enrich, preserving their order
     * @param pageable pagination details
     * @param totalCount total element count, or null to use the collected product count
     * @return the page with updated {@code inStock} flags
     */
    public Mono<PagedResult<ProductResponse>> enrichWithAvailability(
            Flux<ProductResponse> productResponseFlux, Pageable pageable, Long totalCount) {
        return productResponseFlux
                .collectList()
                .flatMap(productResponseList ->
                        Mono.deferContextual(context -> {
                            if (productResponseList.isEmpty()) {
                                return Mono.just(
                                        new PagedResult<>(
                                                new PageImpl<>(
                                                        Collections.emptyList(), pageable, 0)));
                            }

                            String tenantId = resolveTenant(context);
                            List<String> productCodes =
                                    productResponseList.stream()
                                            .map(ProductResponse::productCode)
                                            .toList();

                            return projection
                                    .getAvailabilityBatch(tenantId, productCodes)
                                    .defaultIfEmpty(Collections.emptyMap())
                                    .flatMap(cachedMap -> {
                                        Map<String, Integer> availabilityMap =
                                                new HashMap<>(cachedMap);
                                        List<String> missingCodes =
                                                productCodes.stream()
                                                        .filter(code ->
                                                                !availabilityMap.containsKey(code))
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
                                                                .filter(entry ->
                                                                        entry.getValue() > 0)
                                                                .flatMap(entry ->
                                                                        projection
                                                                                .updateAvailability(
                                                                                        tenantId,
                                                                                        entry
                                                                                                .getKey(),
                                                                                        entry
                                                                                                .getValue()))
                                                                .then(
                                                                        Mono.fromSupplier(() -> {
                                                                            availabilityMap.putAll(
                                                                                    fetchedMap);
                                                                            return availabilityMap;
                                                                        })))
                                                .onErrorResume(ex -> {
                                                    log.warn(
                                                            "Failed to fetch inventory for missing product codes {} (tenant={}); degrading to out of stock",
                                                            missingCodes,
                                                            tenantId,
                                                            ex);
                                                    missingCodes.forEach(code ->
                                                            availabilityMap.putIfAbsent(code, 0));
                                                    return Mono.just(availabilityMap);
                                                });
                                    })
                                    .map(inventoriesMap ->
                                            productResponseList.stream()
                                                    .map(product ->
                                                            product.withInStock(
                                                                    inventoriesMap.getOrDefault(
                                                                                    product
                                                                                            .productCode(),
                                                                                    0)
                                                                            > 0))
                                                    .toList())
                                    .map(updatedList ->
                                            new PagedResult<>(
                                                    new PageImpl<>(
                                                            updatedList,
                                                            pageable,
                                                            totalCount != null
                                                                    ? totalCount
                                                                    : productResponseList.size())));
                        }));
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
                                            // Do not persist zero quantities from HTTP misses:
                                            // timeouts and rate-limit fallbacks return synthetic 0.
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
