/***
<p>
    Licensed under MIT License Copyright (c) 2024-2026 Raja Kolli.
</p>
***/

package com.example.inventoryservice.inventory.shared;

import com.example.common.dto.OrderDto;
import com.example.common.multitenancy.TenantProperties;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.kafka.annotation.KafkaListener;
import tools.jackson.databind.json.JsonMapper;

@TestConfiguration(proxyBeanMethods = false)
public class TestStockOrderListenerConfig {

    private static final Logger log = LoggerFactory.getLogger(TestStockOrderListenerConfig.class);

    private volatile CountDownLatch countDownLatch = new CountDownLatch(1);
    private final List<OrderDto> receivedOrders = new CopyOnWriteArrayList<>();
    private final List<CapturedStockOrder> receivedRecords = new CopyOnWriteArrayList<>();
    private final JsonMapper jsonMapper;
    private final TenantProperties tenantProperties;

    public TestStockOrderListenerConfig(JsonMapper jsonMapper, TenantProperties tenantProperties) {
        this.jsonMapper = jsonMapper;
        this.tenantProperties = tenantProperties;
    }

    public CountDownLatch getCountDownLatch() {
        return countDownLatch;
    }

    public List<OrderDto> getReceivedOrders() {
        return receivedOrders;
    }

    public Optional<CapturedStockOrder> getReceivedRecordByOrderId(Long orderId) {
        return receivedRecords.stream()
                .filter(r -> Objects.equals(r.order().orderId(), orderId))
                .findFirst();
    }

    public void reset() {
        this.countDownLatch = new CountDownLatch(1);
        this.receivedOrders.clear();
        this.receivedRecords.clear();
    }

    @KafkaListener(
            id = "stocks",
            topics = "stock-orders",
            groupId = "inventory",
            properties = {
                // Capture replies produced before the test consumer is assigned a partition.
                "auto.offset.reset=earliest",
                "spring.deserializer.value.delegate.class=org.apache.kafka.common.serialization.ByteArrayDeserializer"
            })
    public void onOrderEvent(ConsumerRecord<String, byte[]> record) {
        OrderDto orderDto = jsonMapper.readValue(record.value(), OrderDto.class);
        Header tenantHeader = record.headers().lastHeader(tenantProperties.getHeaderName());
        String tenantId =
                tenantHeader != null && tenantHeader.value() != null
                        ? new String(tenantHeader.value(), StandardCharsets.UTF_8)
                        : null;
        log.info("Received Order: {} for tenant: {}", orderDto, tenantId);
        receivedOrders.add(orderDto);
        receivedRecords.add(new CapturedStockOrder(orderDto, tenantId));
        countDownLatch.countDown();
    }

    /** Captured stock-orders record payload and tenant header. */
    public record CapturedStockOrder(OrderDto order, @Nullable String tenantId) {}
}
