/***
<p>
    Licensed under MIT License Copyright (c) 2021-2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.services;

import com.example.catalogservice.model.event.InventoryAvailabilityEvent;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class InventoryAvailabilityConsumer {

    private static final Logger log = LoggerFactory.getLogger(InventoryAvailabilityConsumer.class);

    @Bean
    public Consumer<InventoryAvailabilityEvent> inventoryAvailabilityConsumer(
            ProductAvailabilityProjection projection) {
        return event -> {
            if (event == null) {
                return;
            }
            String tenantId =
                    (event.tenantId() == null || event.tenantId().isBlank())
                            ? "default"
                            : event.tenantId();
            try {
                projection
                        .updateAvailability(
                                tenantId, event.productCode(), event.availableQuantity())
                        .doOnError(
                                ex ->
                                        log.error(
                                                "Failed to update availability for tenantId={} productCode={}",
                                                tenantId,
                                                event.productCode(),
                                                ex))
                        .onErrorComplete()
                        .subscribe();
            } catch (Exception ex) {
                log.error(
                        "Failed to process inventory availability event for tenantId={} productCode={}",
                        tenantId,
                        event.productCode(),
                        ex);
            }
        };
    }
}
