/***
<p>
    Licensed under MIT License Copyright (c) 2022-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import com.example.common.logging.Loggable;
import com.example.common.multitenancy.TenantContext;
import com.example.orderservice.model.Address;
import com.example.orderservice.model.request.OrderItemRequest;
import com.example.orderservice.model.request.OrderRequest;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.jspecify.annotations.Nullable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
@Loggable
public class OrderGeneratorService {

    public static final int MAX_GENERATION_BATCH_SIZE = 10_000;
    private static final int NUM_ORDERS = MAX_GENERATION_BATCH_SIZE;
    private static final int BATCH_SIZE = 100;
    private static final SecureRandom RAND = new SecureRandom();

    private final Set<String> processedIdempotencyKeys = ConcurrentHashMap.newKeySet();

    private final OrderService orderService;
    private final CurrentTenantIdentifierResolver<String> tenantResolver;

    public OrderGeneratorService(
            OrderService orderService, CurrentTenantIdentifierResolver<String> tenantResolver) {
        this.orderService = orderService;
        this.tenantResolver = tenantResolver;
    }

    @Async
    public void generateOrders(String idempotencyKey, Integer batchSize) {
        doGenerateOrders(idempotencyKey, batchSize, null);
    }

    @Async
    public void generateOrders(
            String idempotencyKey, Integer batchSize, @Nullable String tenantId) {
        doGenerateOrders(idempotencyKey, batchSize, tenantId);
    }

    private void doGenerateOrders(
            String idempotencyKey, Integer batchSize, @Nullable String tenantId) {
        validateBatchSize(batchSize);
        String effectiveTenant =
                tenantId != null && !tenantId.isBlank()
                        ? tenantId
                        : tenantResolver.resolveCurrentTenantIdentifier();
        String scopedKey = effectiveTenant + ":" + idempotencyKey;
        if (!processedIdempotencyKeys.add(scopedKey)) {
            return;
        }

        int resolvedBatchSize = batchSize != null ? batchSize : NUM_ORDERS;

        IntStream.range(0, resolvedBatchSize)
                .boxed()
                .collect(Collectors.groupingBy(i -> i / BATCH_SIZE))
                .values()
                .parallelStream()
                .forEach(batch -> {
                    List<OrderRequest> orderRequests =
                            batch.stream()
                                    .map(value -> {
                                        List<OrderItemRequest> orderItems =
                                                generateOrderItems(idempotencyKey);
                                        long customerId = RAND.nextLong(100) + 1; // Range 1-100
                                        return new OrderRequest(
                                                customerId,
                                                orderItems,
                                                new Address(
                                                        "Junit Address1" + customerId,
                                                        "AddressLine2" + customerId,
                                                        "city" + customerId,
                                                        "state" + customerId,
                                                        "zipCode" + customerId,
                                                        "country" + customerId));
                                    })
                                    .toList();
                    TenantContext.runWithTenant(
                            effectiveTenant, () -> orderService.saveBatchOrders(orderRequests));
                });
    }

    private static void validateBatchSize(Integer batchSize) {
        if (batchSize != null && (batchSize < 1 || batchSize > MAX_GENERATION_BATCH_SIZE)) {
            throw new IllegalArgumentException(
                    "batchSize must be between 1 and " + MAX_GENERATION_BATCH_SIZE);
        }
    }

    /**
     * Builds two sample order items with distinct product codes and random quantities from one to
     * five. Each unit price is a decimal amount equal to 100 times that item's quantity.
     *
     * @param idempotencyKey batch identifier embedded in both product codes
     * @return the two generated order items
     */
    private List<OrderItemRequest> generateOrderItems(String idempotencyKey) {
        int x = RAND.nextInt(5) + 1;
        int orderItem1 = RAND.nextInt(100);
        int orderItem2 = RAND.nextInt(100);
        if (orderItem1 == orderItem2) {
            orderItem2 = orderItem2 + 1;
        }

        OrderItemRequest orderItemRequest =
                new OrderItemRequest(
                        "ProductCode_" + idempotencyKey + "_" + orderItem1,
                        x,
                        BigDecimal.valueOf(100 * x));

        int y = RAND.nextInt(5) + 1;

        OrderItemRequest orderItemRequest2 =
                new OrderItemRequest(
                        "ProductCode_" + idempotencyKey + "_" + orderItem2,
                        y,
                        BigDecimal.valueOf(100 * y));

        return List.of(orderItemRequest, orderItemRequest2);
    }
}
