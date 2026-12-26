/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.config.kafka;

import static com.example.orderservice.utils.AppConstants.ORDERS_TOPIC;

import com.example.common.dto.OrderDto;
import com.example.common.multitenancy.TenantProperties;
import com.example.orderservice.model.OrderOutboxEvent;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.modulith.events.EventExternalizationConfiguration;
import org.springframework.modulith.events.RoutingTarget;

@Configuration(proxyBeanMethods = false)
class EventExternalizationConfig {

    /**
     * Routes published order outbox events and legacy {@link OrderDto} events to the {@code orders}
     * topic, keyed by the order ID and carrying the captured tenant header when present.
     */
    @Bean
    EventExternalizationConfiguration eventExternalizationConfiguration(
            ObjectProvider<TenantProperties> tenantProperties) {
        // Modulith creates this configuration before configuration properties can be bound.
        return EventExternalizationConfiguration.externalizing()
                .select(event -> event instanceof OrderOutboxEvent || event instanceof OrderDto)
                .mapping(
                        OrderOutboxEvent.class,
                        it -> toKafkaPayload(it, tenantProperties.getObject()))
                .route(
                        OrderOutboxEvent.class,
                        it ->
                                RoutingTarget.forTarget(ORDERS_TOPIC)
                                        .andKey(String.valueOf(it.order().orderId())))
                .route(
                        OrderDto.class,
                        it ->
                                RoutingTarget.forTarget(ORDERS_TOPIC)
                                        .andKey(String.valueOf(it.orderId())))
                .build();
    }

    private Object toKafkaPayload(OrderOutboxEvent event, TenantProperties tenantProperties) {
        String tenantId = event.tenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return event.order();
        }
        return MessageBuilder.withPayload(event.order())
                .setHeader(
                        tenantProperties.getHeaderName(), tenantId.getBytes(StandardCharsets.UTF_8))
                .build();
    }
}
