/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveHashOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Maintains a tenant-scoped Redis Hash projection ({@code catalog:availability:{tenantId}}) mapping
 * {@code productCode} to {@code availableQuantity}. All Redis errors are logged and swallowed so
 * callers can gracefully fall back to the authoritative source.
 */
@Component
public class ProductAvailabilityProjection {

    private static final Logger log = LoggerFactory.getLogger(ProductAvailabilityProjection.class);
    private static final String KEY_PREFIX = "catalog:availability:";
    private static final Duration PROJECTION_TTL = Duration.ofMinutes(2);

    private final ReactiveStringRedisTemplate redisTemplate;
    private final ReactiveHashOperations<String, String, String> availability;

    public ProductAvailabilityProjection(ReactiveStringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.availability = redisTemplate.opsForHash();
    }

    /**
     * Updates the projected available quantity for a product in the tenant's Redis hash. Redis
     * errors are logged and swallowed.
     *
     * @param tenantId tenant identifier scoping the hash key
     * @param productCode product code hash field
     * @param availableQuantity projected available quantity
     * @return empty {@link Mono} once complete or after swallowing a Redis error
     */
    public Mono<Void> updateAvailability(
            String tenantId, String productCode, int availableQuantity) {
        String key = key(tenantId);
        return availability
                .put(key, productCode, Integer.toString(availableQuantity))
                .then(redisTemplate.expire(key, PROJECTION_TTL))
                .then()
                .onErrorResume(ex -> {
                    log.warn(
                            "Failed to update availability projection in Redis for key='{}', productCode='{}': {}",
                            key,
                            productCode,
                            ex.getMessage());
                    return Mono.empty();
                });
    }

    /**
     * Fetches projected available quantities for a batch of product codes from the tenant's Redis
     * hash using HMGET. Returns an empty map for empty input or on Redis error.
     *
     * @param tenantId tenant identifier scoping the hash key
     * @param productCodes product codes to look up
     * @return map of found {@code productCode} to {@code availableQuantity}
     */
    public Mono<Map<String, Integer>> getAvailabilityBatch(
            String tenantId, List<String> productCodes) {
        if (productCodes.isEmpty()) {
            return Mono.just(Collections.emptyMap());
        }
        String key = key(tenantId);
        return availability
                .multiGet(key, productCodes)
                .map(values -> {
                    Map<String, Integer> result = new HashMap<>();
                    int limit = Math.min(productCodes.size(), values.size());
                    for (int i = 0; i < limit; i++) {
                        Integer quantity = toInteger(values.get(i));
                        if (quantity != null) {
                            result.put(productCodes.get(i), quantity);
                        }
                    }
                    return result;
                })
                .onErrorResume(ex -> {
                    log.warn(
                            "Failed to read availability projection batch from Redis for key='{}': {}",
                            key,
                            ex.getMessage());
                    return Mono.just(Collections.emptyMap());
                });
    }

    /**
     * Fetches the projected available quantity for a single product code from the tenant's Redis
     * hash using HGET. Returns an empty {@link Mono} on cache miss or Redis error.
     *
     * @param tenantId tenant identifier scoping the hash key
     * @param productCode product code hash field
     * @return projected quantity, or empty {@link Mono} on miss or error
     */
    public Mono<Integer> getAvailability(String tenantId, String productCode) {
        String key = key(tenantId);
        return availability
                .get(key, productCode)
                .mapNotNull(this::toInteger)
                .onErrorResume(ex -> {
                    log.warn(
                            "Failed to read availability projection from Redis for key='{}', productCode='{}': {}",
                            key,
                            productCode,
                            ex.getMessage());
                    return Mono.empty();
                });
    }

    private String key(String tenantId) {
        return KEY_PREFIX + tenantId;
    }

    private @Nullable Integer toInteger(@Nullable String value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            log.warn(
                    "Invalid integer value '{}' in availability projection: {}",
                    value,
                    ex.getMessage());
            return null;
        }
    }
}
