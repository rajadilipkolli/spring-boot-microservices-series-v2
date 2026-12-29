/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.inventoryservice.inventory.config;

import com.example.common.multitenancy.TenantProperties;
import com.example.inventoryservice.inventory.events.InventoryAvailabilityEvent;
import com.example.inventoryservice.inventory.events.InventoryProcessedEvent;
import java.nio.charset.StandardCharsets;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.support.converter.ByteArrayJacksonJsonMessageConverter;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.modulith.events.EventExternalizationConfiguration;
import org.springframework.modulith.events.RoutingTarget;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class EventExternalizationConfig {

    /**
     * Selects events annotated for externalization, unwraps the {@code OrderDto} payload with the
     * captured tenant header when present, and routes inventory outcomes to {@code stock-orders}
     * keyed by the order ID as a string.
     */
    @Bean
    EventExternalizationConfiguration eventExternalizationConfiguration(
            ObjectProvider<TenantProperties> tenantProperties) {
        // Modulith creates this configuration before configuration properties can be bound.
        return EventExternalizationConfiguration.externalizing()
                .select(EventExternalizationConfiguration.annotatedAsExternalized())
                .mapping(
                        InventoryProcessedEvent.class,
                        it -> toKafkaPayload(it, tenantProperties.getObject()))
                .route(
                        InventoryProcessedEvent.class,
                        it ->
                                RoutingTarget.forTarget("stock-orders")
                                        .andKey(String.valueOf(it.order().orderId())))
                .mapping(
                        InventoryAvailabilityEvent.class,
                        it -> toAvailabilityPayload(it, tenantProperties.getObject()))
                .route(
                        InventoryAvailabilityEvent.class,
                        it ->
                                RoutingTarget.forTarget("inventory-availability")
                                        .andKey(it.tenantId() + ":" + it.productCode()))
                .build();
    }

    private Object toAvailabilityPayload(
            InventoryAvailabilityEvent event, TenantProperties tenantProperties) {
        String tenantId = event.tenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return event;
        }
        return MessageBuilder.withPayload(event)
                .setHeader(
                        tenantProperties.getHeaderName(), tenantId.getBytes(StandardCharsets.UTF_8))
                .build();
    }

    private Object toKafkaPayload(
            InventoryProcessedEvent event, TenantProperties tenantProperties) {
        String tenantId = event.tenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return event.order();
        }
        return MessageBuilder.withPayload(event.order())
                .setHeader(
                        tenantProperties.getHeaderName(), tenantId.getBytes(StandardCharsets.UTF_8))
                .build();
    }

    /**
     * Configures the message converter for event externalization without type headers, preventing
     * internal class names from leaking across service boundaries.
     */
    @Bean
    ByteArrayJacksonJsonMessageConverter byteArrayJacksonJsonMessageConverter(
            ObjectProvider<JsonMapper> jsonMapper, TenantProperties tenantProperties) {
        return new ByteArrayJacksonJsonMessageConverter(jsonMapper.getIfUnique(JsonMapper::new)) {
            /**
             * Preserves the tenant header without adding Java type information to Kafka records.
             */
            @Override
            protected Headers initialRecordHeaders(Message<?> message) {
                RecordHeaders headers = new RecordHeaders();
                Object tenantId = message.getHeaders().get(tenantProperties.getHeaderName());
                if (tenantId instanceof byte[] tenantIdBytes) {
                    headers.add(tenantProperties.getHeaderName(), tenantIdBytes);
                }
                return headers;
            }
        };
    }
}
