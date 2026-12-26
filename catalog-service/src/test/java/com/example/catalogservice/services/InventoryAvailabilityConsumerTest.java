/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.services;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.catalogservice.model.event.InventoryAvailabilityEvent;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;

@ExtendWith(MockitoExtension.class)
class InventoryAvailabilityConsumerTest {

    @Mock private ProductAvailabilityProjection projection;

    @Test
    void shouldInvokeProjectionUpdateAvailabilityForIncomingEvent() {
        InventoryAvailabilityConsumer config = new InventoryAvailabilityConsumer();
        Consumer<InventoryAvailabilityEvent> consumer =
                config.inventoryAvailabilityConsumer(projection);

        when(projection.updateAvailability("tenant-a", "P100", 12)).thenReturn(Mono.empty());

        consumer.accept(new InventoryAvailabilityEvent("tenant-a", "P100", 12));

        verify(projection).updateAvailability("tenant-a", "P100", 12);
    }
}
