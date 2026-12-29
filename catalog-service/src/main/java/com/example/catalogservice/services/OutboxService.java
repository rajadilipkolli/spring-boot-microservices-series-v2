/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import com.example.catalogservice.entities.OutboxEvent;
import com.example.catalogservice.entities.OutboxEventStatus;
import com.example.catalogservice.entities.OutboxPayload;
import com.example.catalogservice.repositories.OutboxEventRepository;
import com.example.common.multitenancy.TenantContext;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/**
 * Transactional helper that serializes domain events and writes them to the outbox table. Outbox
 * events are later claimed and published to Kafka by {@link OutboxPublisherService}.
 */
@Service
public class OutboxService {

    private static final Logger log = LoggerFactory.getLogger(OutboxService.class);

    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;

    /**
     * Creates the outbox service with its repository and JSON serializer.
     *
     * @param outboxEventRepository repository used to persist outbox events
     * @param jsonMapper mapper used to serialize event payloads to JSON
     */
    public OutboxService(OutboxEventRepository outboxEventRepository, JsonMapper jsonMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.jsonMapper = jsonMapper;
    }

    /**
     * Serializes the payload immediately and saves a pending outbox event. Serialization failures
     * reach the caller immediately; repository failures propagate through the returned publisher.
     *
     * <p>A subscription without a tenant uses the legacy default tenant, as product creation does.
     *
     * @param aggregateType type of aggregate that produced the event
     * @param aggregateId identifier of the aggregate
     * @param eventType type of event to publish
     * @param payload event data to serialize as JSON
     * @return a publisher that saves and emits the new event on subscription
     */
    @Transactional
    public Mono<OutboxEvent> createOutboxEvent(
            String aggregateType, String aggregateId, String eventType, Object payload) {
        String payloadString = jsonMapper.writeValueAsString(payload);
        return Mono.deferContextual(ctx -> {
            OutboxEvent event =
                    new OutboxEvent()
                            .setId(UUID.randomUUID())
                            .setTenantId(TenantContext.getFromReactorContext(ctx).orElse("default"))
                            .setAggregateType(aggregateType)
                            .setAggregateId(aggregateId)
                            .setEventType(eventType)
                            .setPayload(new OutboxPayload(payloadString))
                            .setStatus(OutboxEventStatus.PENDING)
                            .setNew(true)
                            .setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC))
                            .setRetryCount(0);

            log.info(
                    "Saving outbox event: {} for aggregate: {} to database",
                    event.getId(),
                    aggregateId);
            return outboxEventRepository.save(event);
        });
    }
}
