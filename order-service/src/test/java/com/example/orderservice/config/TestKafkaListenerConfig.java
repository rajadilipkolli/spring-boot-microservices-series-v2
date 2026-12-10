/***
<p>
    Licensed under MIT License Copyright (c) 2023-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.config;

import com.example.common.dto.OrderDto;
import com.example.common.multitenancy.TenantProperties;
import com.example.orderservice.utils.AppConstants;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.kafka.annotation.KafkaListener;
import tools.jackson.databind.json.JsonMapper;

@TestConfiguration(proxyBeanMethods = false)
public class TestKafkaListenerConfig {

    private static final Logger log = LoggerFactory.getLogger(TestKafkaListenerConfig.class);

    private final BlockingQueue<OrderDto> messages = new LinkedBlockingQueue<>();
    private final BlockingQueue<CapturedOrderRecord> records = new LinkedBlockingQueue<>();
    private final TenantProperties tenantProperties;
    private final JsonMapper jsonMapper;

    public TestKafkaListenerConfig(TenantProperties tenantProperties, JsonMapper jsonMapper) {
        this.tenantProperties = tenantProperties;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(
            id = "orders-test",
            topics = AppConstants.ORDERS_TOPIC,
            groupId = "orders-test-group")
    public void onOrderEvent(ConsumerRecord<String, String> record) {
        OrderDto orderDto = jsonMapper.readValue(record.value(), OrderDto.class);
        String tenantId = extractTenantId(record);
        log.info("Received Order Payload in test: {} for tenant: {}", orderDto, tenantId);
        records.offer(new CapturedOrderRecord(orderDto, tenantId));
        messages.offer(orderDto);
    }

    public OrderDto pollPayload(long timeout, TimeUnit unit) throws InterruptedException {
        return messages.poll(timeout, unit);
    }

    public Optional<OrderDto> getMessageByOrderId(Long orderId) {
        return messages.stream().filter(m -> Objects.equals(m.orderId(), orderId)).findFirst();
    }

    public Optional<CapturedOrderRecord> getRecordByOrderIdAndStatus(Long orderId, String status) {
        return records.stream()
                .filter(r ->
                        r.order() != null
                                && Objects.equals(r.order().orderId(), orderId)
                                && Objects.equals(r.order().status(), status))
                .findFirst();
    }

    private @Nullable String extractTenantId(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader(tenantProperties.getHeaderName());
        return header != null && header.value() != null
                ? new String(header.value(), StandardCharsets.UTF_8)
                : null;
    }

    public void reset() {
        messages.clear();
        records.clear();
    }

    /** Captured Kafka record payload and resolved tenant header value. */
    public record CapturedOrderRecord(OrderDto order, @Nullable String tenantId) {}
}
