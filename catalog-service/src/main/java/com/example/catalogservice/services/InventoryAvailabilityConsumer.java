/*
 * Licensed under the MIT License.
 * Copyright (c) 2021-2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import com.example.catalogservice.model.event.InventoryAvailabilityEvent;
import com.example.common.multitenancy.TenantProperties;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

/**
 * Spring Cloud Stream consumer applying {@link InventoryAvailabilityEvent} snapshots to Redis
 * before acknowledging the Kafka record. Blocking for the bounded write is performed exclusively on
 * the Kafka listener thread so catalog request processing remains fully reactive.
 */
@Configuration("inventoryAvailabilityConsumerConfig")
public class InventoryAvailabilityConsumer {

    private static final Logger log = LoggerFactory.getLogger(InventoryAvailabilityConsumer.class);
    static final Duration WRITE_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    public Consumer<Message<InventoryAvailabilityEvent>> inventoryAvailabilityConsumer(
            ProductAvailabilityProjection projection, @Nullable TenantProperties tenantProperties) {
        String tenantHeader =
                tenantProperties != null ? tenantProperties.getHeaderName() : "X-Tenant-Id";
        return message -> {
            if (message == null || message.getPayload() == null) {
                throw new IllegalArgumentException("Inventory availability event payload is null");
            }
            InventoryAvailabilityEvent event = message.getPayload();
            if (event.productCode() == null || event.productCode().isBlank()) {
                throw new IllegalArgumentException("Inventory availability productCode is blank");
            }
            if (event.availableQuantity() < 0) {
                throw new IllegalArgumentException(
                        "Inventory availability quantity must be non-negative");
            }
            if (event.revision() < 0) {
                throw new IllegalArgumentException(
                        "Inventory availability revision must be non-negative");
            }
            String headerTenant = readTenantHeader(message.getHeaders().get(tenantHeader));
            String payloadTenant =
                    (event.tenantId() == null || event.tenantId().isBlank())
                            ? null
                            : event.tenantId();
            if (headerTenant != null
                    && payloadTenant != null
                    && !headerTenant.equals(payloadTenant)) {
                throw new IllegalArgumentException(
                        "Tenant mismatch between header '"
                                + headerTenant
                                + "' and payload '"
                                + payloadTenant
                                + "'");
            }
            String tenantId =
                    payloadTenant != null
                            ? payloadTenant
                            : (headerTenant != null ? headerTenant : "default");

            Boolean applied =
                    projection
                            .applyEventAvailability(
                                    tenantId,
                                    event.productCode(),
                                    event.availableQuantity(),
                                    event.revision())
                            .block(WRITE_TIMEOUT);
            log.debug(
                    "Processed inventory availability event tenantId={} productCode={} qty={} rev={} applied={}",
                    tenantId,
                    event.productCode(),
                    event.availableQuantity(),
                    event.revision(),
                    applied);
        };
    }

    private @Nullable String readTenantHeader(@Nullable Object headerValue) {
        if (headerValue == null) {
            return null;
        }
        String raw =
                headerValue instanceof byte[] bytes
                        ? new String(bytes, StandardCharsets.UTF_8)
                        : headerValue.toString();
        return raw.isBlank() ? null : raw.trim();
    }
}
