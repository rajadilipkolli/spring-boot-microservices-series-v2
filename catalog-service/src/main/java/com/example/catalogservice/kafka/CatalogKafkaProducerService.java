/***
<p>
    Licensed under MIT License Copyright (c) 2024-2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.kafka;

import com.example.common.logging.Loggable;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Kafka producer for catalog events.
 *
 * <p>Note: StringSerializer + use-native-encoding=true is deliberately chosen on the
 * inventory-out-0 binding to pre-serialize the JSON payload and avoid Kafka type-header
 * (__TypeId__) leakage. The contentType=application/json binding property is decorative under
 * native encoding.
 */
@Service
@Loggable
public class CatalogKafkaProducerService {

    private final StreamBridge streamBridge;

    private final String tenantHeader;

    public CatalogKafkaProducerService(
            StreamBridge streamBridge,
            @Value("${app.multitenancy.header-name:X-Tenant-Id}") String tenantHeader) {
        this.tenantHeader = tenantHeader;
        this.streamBridge = streamBridge;
    }

    public Mono<Boolean> send(String key, String payload, String tenantId) {
        return Mono.fromCallable(
                        () -> {
                            Message<String> message =
                                    MessageBuilder.withPayload(payload)
                                            .setHeader(KafkaHeaders.KEY, key)
                                            .setHeader(
                                                    tenantHeader,
                                                    tenantId.getBytes(StandardCharsets.UTF_8))
                                            .build();
                            return streamBridge.send("inventory-out-0", message);
                        })
                .subscribeOn(Schedulers.boundedElastic());
    }
}
