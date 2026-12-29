/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import com.example.catalogservice.config.ApplicationProperties;
import com.example.catalogservice.entities.OutboxEvent;
import com.example.catalogservice.entities.OutboxEventStatus;
import com.example.catalogservice.kafka.CatalogKafkaProducerService;
import com.example.catalogservice.repositories.OutboxEventRepository;
import com.example.common.multitenancy.TenantContext;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicBoolean;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Scheduled publisher that claims pending outbox events and delivers them to Kafka. Runs at a
 * configurable fixed delay, guarded by ShedLock for distributed environments. Failed deliveries are
 * retried up to the configured limit before the event is marked as permanently failed. A reentrance
 * guard prevents overlapping runs within the same JVM.
 */
@Service
public class OutboxPublisherService {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisherService.class);

    private final OutboxEventRepository outboxEventRepository;
    private final CatalogKafkaProducerService catalogKafkaProducer;
    private final ApplicationProperties properties;
    private final Counter publishedEventCounter;
    private final Counter failedEventCounter;
    private final AtomicBoolean isPublishing = new AtomicBoolean(false);

    /**
     * Creates the outbox publisher and registers its published and failed event counters.
     *
     * @param outboxEventRepository repository used to claim and update outbox events
     * @param catalogKafkaProducer producer used to send event payloads to Kafka
     * @param properties configuration for retries and processing lock timeouts
     * @param meterRegistry registry for publishing outcome counters
     */
    public OutboxPublisherService(
            OutboxEventRepository outboxEventRepository,
            CatalogKafkaProducerService catalogKafkaProducer,
            ApplicationProperties properties,
            MeterRegistry meterRegistry) {
        this.outboxEventRepository = outboxEventRepository;
        this.catalogKafkaProducer = catalogKafkaProducer;
        this.properties = properties;

        this.publishedEventCounter =
                Counter.builder("outbox.events.published.count")
                        .description("Total number of outbox events published")
                        .register(meterRegistry);
        this.failedEventCounter =
                Counter.builder("outbox.events.failed.count")
                        .description("Total number of outbox events failed")
                        .register(meterRegistry);
    }

    /**
     * Claims and publishes up to 100 pending events, blocking until the publisher terminates. Skips
     * the run if this instance is already publishing. Publisher errors are suppressed, and the
     * local publishing guard is released even when the run fails.
     */
    @Scheduled(fixedDelayString = "${application.outbox.publish-delay:5000}")
    @SchedulerLock(name = "scheduledPublishLock")
    public void scheduledPublish() {
        if (isPublishing.compareAndSet(false, true)) {
            try {
                this.publishEvents()
                        .doOnNext(event -> log.debug("Published outbox event: {}", event.getId()))
                        .doOnError(ex ->
                                log.error("Error occurred while publishing outbox events", ex))
                        .onErrorComplete()
                        .blockLast();
            } finally {
                isPublishing.set(false);
            }
        }
    }

    /**
     * Claims up to 100 pending events and sends them to Kafka when the returned flux is subscribed.
     *
     * @return the saved events after recording publishing success or failure
     */
    public Flux<OutboxEvent> publishEvents() {
        return this.claimEvents().flatMap(this::publishEvent);
    }

    /**
     * Claims up to 100 pending events for processing when the returned flux is subscribed.
     *
     * @return the events atomically marked as processing by the repository
     */
    public Flux<OutboxEvent> claimEvents() {
        return outboxEventRepository.claimPendingEvents(100);
    }

    private Mono<OutboxEvent> publishEvent(OutboxEvent event) {
        log.info("Sending outbox event to Kafka: {}", event.getId());
        return catalogKafkaProducer
                .send(event.getAggregateId(), event.getPayload().content(), event.getTenantId())
                .flatMap(success -> {
                    if (success) {
                        return handleSuccess(event);
                    } else {
                        return handleFailure(event, "Kafka send returned false");
                    }
                })
                .onErrorResume(ex -> handleFailure(event, ex.getMessage()));
    }

    /**
     * Marks the supplied event as published with the current processing time and saves it.
     *
     * @return the saved event, or an empty Mono on an optimistic locking conflict; other
     *     persistence errors propagate to the caller
     */
    private Mono<OutboxEvent> handleSuccess(OutboxEvent event) {
        event.setStatus(OutboxEventStatus.PUBLISHED)
                .setProcessedAt(OffsetDateTime.now(ZoneOffset.UTC));
        return saveWithEventTenant(event)
                .doOnSuccess(_ -> publishedEventCounter.increment())
                .onErrorResume(
                        OptimisticLockingFailureException.class,
                        _ -> {
                            log.warn(
                                    "Optimistic locking conflict on OutboxEvent {}: skipping",
                                    event.getId());
                            return Mono.empty();
                        });
    }

    /**
     * Records a publishing failure and saves the event. Below the configured retry limit, marks it
     * pending and increments its retry count; otherwise marks it failed with the current terminal
     * processing time.
     *
     * @param error the message stored on the event
     * @return the saved event, or an empty Mono on an optimistic locking conflict; other
     *     persistence errors propagate to the caller
     */
    private Mono<OutboxEvent> handleFailure(OutboxEvent event, String error) {
        if (event.getRetryCount() < properties.outbox().getMaxRetries()) {
            log.warn(
                    "Retrying event {} (attempt {}): {}",
                    event.getId(),
                    event.getRetryCount() + 1,
                    error);
            event.setStatus(OutboxEventStatus.PENDING)
                    .setRetryCount(event.getRetryCount() + 1)
                    .setErrorMessage(error);
        } else {
            log.error("Event {} failed after max retries: {}", event.getId(), error);
            event.setStatus(OutboxEventStatus.FAILED)
                    .setProcessedAt(OffsetDateTime.now(ZoneOffset.UTC))
                    .setErrorMessage(error);
            return saveWithEventTenant(event)
                    .doOnSuccess(saved -> failedEventCounter.increment())
                    .onErrorResume(
                            OptimisticLockingFailureException.class,
                            ex -> {
                                log.warn(
                                        "Optimistic locking conflict on OutboxEvent {}: skipping",
                                        event.getId());
                                return Mono.empty();
                            });
        }
        return saveWithEventTenant(event)
                .onErrorResume(
                        OptimisticLockingFailureException.class,
                        ex -> {
                            log.warn(
                                    "Optimistic locking conflict on OutboxEvent {}: skipping",
                                    event.getId());
                            return Mono.empty();
                        });
    }

    private Mono<OutboxEvent> saveWithEventTenant(OutboxEvent event) {
        Mono<OutboxEvent> saveMono = outboxEventRepository.save(event);
        String tenantId = event.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return saveMono;
        }
        return saveMono.contextWrite(TenantContext.withReactorContext(tenantId));
    }
}
