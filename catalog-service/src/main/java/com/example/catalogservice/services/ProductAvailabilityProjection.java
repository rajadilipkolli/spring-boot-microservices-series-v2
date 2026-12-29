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
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Maintains tenant-scoped Redis Hash availability projections:
 *
 * <ul>
 *   <li>Event projection ({@code catalog:availability:v2:{tenantId}}): stores {@code
 *       revision:availableQuantity} per {@code productCode}, updated atomically via Lua only when
 *       the incoming revision is newer. Write failures propagate so Kafka retries/DLQ trigger.
 *   <li>Legacy HTTP warming hash ({@code catalog:availability:{tenantId}}): best-effort 2-minute
 *       TTL cache independent of event entries.
 * </ul>
 */
@Component
public class ProductAvailabilityProjection {

    private static final Logger log = LoggerFactory.getLogger(ProductAvailabilityProjection.class);
    private static final String LEGACY_KEY_PREFIX = "catalog:availability:";
    private static final String V2_KEY_PREFIX = "catalog:availability:v2:";
    private static final Duration PROJECTION_TTL = Duration.ofMinutes(2);

    private static final DefaultRedisScript<Long> COMPARE_AND_SET_REVISION_SCRIPT =
            new DefaultRedisScript<>(
                    """
                    local current = redis.call('HGET', KEYS[1], ARGV[1])
                    local incomingRev = tonumber(ARGV[2])
                    local incomingVal = ARGV[2] .. ':' .. ARGV[3]
                    if not current then
                        redis.call('HSET', KEYS[1], ARGV[1], incomingVal)
                        return 1
                    end
                    local sep = string.find(current, ':', 1, true)
                    if not sep then
                        redis.call('HSET', KEYS[1], ARGV[1], incomingVal)
                        return 1
                    end
                    local currentRev = tonumber(string.sub(current, 1, sep - 1))
                    if not currentRev or incomingRev > currentRev then
                        redis.call('HSET', KEYS[1], ARGV[1], incomingVal)
                        return 1
                    end
                    return 0
                    """,
                    Long.class);

    private final ReactiveStringRedisTemplate redisTemplate;
    private final ReactiveHashOperations<String, String, String> availability;

    public ProductAvailabilityProjection(ReactiveStringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.availability = redisTemplate.opsForHash();
    }

    /**
     * Atomically applies an event-sourced availability snapshot if its revision is strictly newer
     * than the currently stored revision. Errors propagate so Kafka binder retries and DLQ handle
     * transient Redis failures.
     *
     * @param tenantId tenant identifier scoping the hash key
     * @param productCode product code hash field
     * @param availableQuantity projected available quantity (including zero)
     * @param revision monotonic per-row revision from inventory-service
     * @return {@code true} if applied, {@code false} if ignored as duplicate or stale
     */
    public Mono<Boolean> applyEventAvailability(
            String tenantId, String productCode, int availableQuantity, long revision) {
        String key = v2Key(tenantId);
        return redisTemplate
                .execute(
                        COMPARE_AND_SET_REVISION_SCRIPT,
                        List.of(key),
                        List.of(
                                productCode,
                                Long.toString(revision),
                                Integer.toString(availableQuantity)))
                .next()
                .map(result -> Long.valueOf(1L).equals(result))
                .defaultIfEmpty(false);
    }

    /**
     * Updates the legacy HTTP-warmed available quantity for a product in the tenant's Redis hash.
     * Redis errors are logged and swallowed.
     *
     * @param tenantId tenant identifier scoping the hash key
     * @param productCode product code hash field
     * @param availableQuantity projected available quantity
     * @return empty {@link Mono} once complete or after swallowing a Redis error
     */
    public Mono<Void> updateAvailability(
            String tenantId, String productCode, int availableQuantity) {
        String key = legacyKey(tenantId);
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
     * Fetches projected available quantities for a batch of product codes, preferring event-sourced
     * v2 entries and falling back to the legacy HTTP hash for missing codes. Returns an empty map
     * for empty input or on Redis error.
     */
    public Mono<Map<String, Integer>> getAvailabilityBatch(
            String tenantId, List<String> productCodes) {
        return getAvailabilityBatch(tenantId, productCodes, false);
    }

    /**
     * Fetches projected available quantities for a batch of product codes. When {@code
     * projectionOnly} is true, only the event-sourced v2 hash is consulted.
     */
    public Mono<Map<String, Integer>> getAvailabilityBatch(
            String tenantId, List<String> productCodes, boolean projectionOnly) {
        if (productCodes.isEmpty()) {
            return Mono.just(Collections.emptyMap());
        }
        String v2Key = v2Key(tenantId);
        return availability
                .multiGet(v2Key, productCodes)
                .map(values -> parseBatch(productCodes, values, true))
                .onErrorResume(ex -> {
                    log.warn(
                            "Failed to read v2 availability projection batch from Redis for key='{}': {}",
                            v2Key,
                            ex.getMessage());
                    return Mono.just(new HashMap<>());
                })
                .flatMap(v2Map -> {
                    if (projectionOnly) {
                        return Mono.just(v2Map);
                    }
                    List<String> missing =
                            productCodes.stream().filter(code -> !v2Map.containsKey(code)).toList();
                    if (missing.isEmpty()) {
                        return Mono.just(v2Map);
                    }
                    String legacyKey = legacyKey(tenantId);
                    return availability
                            .multiGet(legacyKey, missing)
                            .map(values -> {
                                Map<String, Integer> merged = new HashMap<>(v2Map);
                                merged.putAll(parseBatch(missing, values, false));
                                return merged;
                            })
                            .onErrorResume(ex -> {
                                log.warn(
                                        "Failed to read legacy availability projection batch from Redis for key='{}': {}",
                                        legacyKey,
                                        ex.getMessage());
                                return Mono.just(v2Map);
                            });
                });
    }

    /**
     * Fetches the projected available quantity for a single product code, preferring v2 event data
     * over the legacy HTTP hash. Returns an empty {@link Mono} on miss or Redis error.
     */
    public Mono<Integer> getAvailability(String tenantId, String productCode) {
        String v2Key = v2Key(tenantId);
        return availability
                .get(v2Key, productCode)
                .mapNotNull(this::parseV2Quantity)
                .onErrorResume(ex -> {
                    log.warn(
                            "Failed to read v2 availability projection from Redis for key='{}', productCode='{}': {}",
                            v2Key,
                            productCode,
                            ex.getMessage());
                    return Mono.empty();
                })
                .switchIfEmpty(
                        Mono.defer(() -> {
                            String legacyKey = legacyKey(tenantId);
                            return availability
                                    .get(legacyKey, productCode)
                                    .mapNotNull(this::toInteger)
                                    .onErrorResume(ex -> {
                                        log.warn(
                                                "Failed to read availability projection from Redis for key='{}', productCode='{}': {}",
                                                legacyKey,
                                                productCode,
                                                ex.getMessage());
                                        return Mono.empty();
                                    });
                        }));
    }

    private Map<String, Integer> parseBatch(
            List<String> productCodes, List<String> values, boolean v2Format) {
        Map<String, Integer> result = new HashMap<>();
        int limit = Math.min(productCodes.size(), values.size());
        for (int i = 0; i < limit; i++) {
            Integer quantity = v2Format ? parseV2Quantity(values.get(i)) : toInteger(values.get(i));
            if (quantity != null) {
                result.put(productCodes.get(i), quantity);
            }
        }
        return result;
    }

    private @Nullable Integer parseV2Quantity(@Nullable String value) {
        if (value == null) {
            return null;
        }
        int sep = value.indexOf(':');
        if (sep < 0 || sep + 1 >= value.length()) {
            return null;
        }
        return toInteger(value.substring(sep + 1));
    }

    private String legacyKey(String tenantId) {
        return LEGACY_KEY_PREFIX + tenantId;
    }

    private String v2Key(String tenantId) {
        return V2_KEY_PREFIX + tenantId;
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
