/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import com.example.catalogservice.config.ApplicationProperties;
import com.example.catalogservice.entities.OutboxEventStatus;
import com.example.catalogservice.repositories.OutboxEventRepository;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Scheduled service that keeps the outbox table healthy. It refreshes event-count gauges, purges
 * published events older than the configured retention period, removes failed events past their
 * extended retention period, and reclaims processing-locked events that have exceeded the lock
 * timeout so that they can be retried.
 */
@Service
public class OutboxHousekeepingService {

    private static final Logger log = LoggerFactory.getLogger(OutboxHousekeepingService.class);
    private static final Duration HOUSEKEEPING_TIMEOUT = Duration.ofSeconds(30);

    private final OutboxEventRepository outboxEventRepository;
    private final ApplicationProperties properties;
    private final AtomicLong pendingCount = new AtomicLong(0);
    private final AtomicLong publishedCount = new AtomicLong(0);
    private final AtomicLong failedCount = new AtomicLong(0);

    private final int retentionDays;
    private final int failedRetentionDays;

    public OutboxHousekeepingService(
            OutboxEventRepository outboxEventRepository,
            ApplicationProperties properties,
            MeterRegistry meterRegistry,
            @Value("${application.outbox.retention-days:7}") int retentionDays,
            @Value("${application.outbox.failed-retention-days:30}") int failedRetentionDays) {
        this.outboxEventRepository = outboxEventRepository;
        this.properties = properties;
        this.retentionDays = retentionDays;
        this.failedRetentionDays = failedRetentionDays;

        meterRegistry.gauge("outbox.events.pending", pendingCount);
        meterRegistry.gauge("outbox.events.published", publishedCount);
        meterRegistry.gauge("outbox.events.failed", failedCount);
    }

    /**
     * Validates the configured retention periods during initialization.
     *
     * @throws IllegalArgumentException if either retention period is negative
     */
    @PostConstruct
    void validateRetentionDays() {
        if (retentionDays < 0) {
            throw new IllegalArgumentException(
                    "application.outbox.retention-days must be zero or positive");
        }
        if (failedRetentionDays < 0) {
            throw new IllegalArgumentException(
                    "application.outbox.failed-retention-days must be zero or positive");
        }
    }

    /**
     * Refreshes the local pending, published, and failed event gauges, blocking until completion.
     * Query errors emitted by the publisher are suppressed; gauges already refreshed retain their
     * new values, and remaining gauges keep their previous values.
     */
    @Scheduled(fixedDelayString = "${application.outbox.housekeeping-delay:10000}")
    public void updateMetrics() {
        outboxEventRepository
                .countByStatus(OutboxEventStatus.PENDING)
                .doOnNext(pendingCount::set)
                .then(outboxEventRepository.countByStatus(OutboxEventStatus.PUBLISHED))
                .doOnNext(publishedCount::set)
                .then(outboxEventRepository.countByStatus(OutboxEventStatus.FAILED))
                .doOnNext(failedCount::set)
                .doOnError(ex -> log.warn("Failed to refresh outbox metrics", ex))
                .onErrorComplete()
                .block(HOUSEKEEPING_TIMEOUT);
    }

    /**
     * Deletes published events created strictly before the retention cutoff and waits for
     * completion. The cutoff is the current time minus {@code application.outbox.retention-days}
     * (default seven days); zero uses the current time. Deletion errors emitted by the publisher
     * are suppressed.
     */
    @Scheduled(cron = "0 0 1 * * *") // Daily at 1 AM
    @SchedulerLock(name = "cleanupPublishedEventsLock")
    public void cleanupPublishedEvents() {
        OffsetDateTime threshold = OffsetDateTime.now(ZoneOffset.UTC).minusDays(retentionDays);
        log.info("Starting cleanup of published events older than {}", threshold);
        outboxEventRepository
                .deleteAllByStatusAndCreatedAtBefore(OutboxEventStatus.PUBLISHED, threshold)
                .doOnSuccess(v -> log.info("Successfully cleaned up {} old published events", v))
                .doOnError(e -> log.error("Error during outbox cleanup", e))
                .onErrorComplete()
                .block(HOUSEKEEPING_TIMEOUT);
    }

    /**
     * Deletes events that failed strictly before the retention cutoff and waits for completion.
     * Events without a recorded terminal processing time are retained. The cutoff is the current
     * time minus {@code application.outbox.failed-retention-days} (default 30 days); zero uses the
     * current time. Deletion errors emitted by the publisher are suppressed.
     */
    @Scheduled(cron = "0 0 2 * * *") // Daily at 2 AM
    @SchedulerLock(name = "cleanupFailedEventsLock")
    public void cleanupFailedEvents() {
        OffsetDateTime threshold =
                OffsetDateTime.now(ZoneOffset.UTC).minusDays(failedRetentionDays);
        log.info("Starting cleanup of failed events older than {}", threshold);
        outboxEventRepository
                .deleteAllByStatusAndProcessedAtBefore(OutboxEventStatus.FAILED, threshold)
                .doOnSuccess(v -> log.info("Successfully cleaned up {} old failed events", v))
                .doOnError(e -> log.error("Error during failed outbox cleanup", e))
                .onErrorComplete()
                .block(HOUSEKEEPING_TIMEOUT);
    }

    /**
     * Reclaims processing events locked longer than the configured lock timeout and waits for
     * completion. Increments retry counts, marking events failed when the new count reaches the
     * retry limit and pending otherwise. Errors emitted by the publisher are suppressed.
     */
    @Scheduled(cron = "${application.outbox.reaper-cron:0 */1 * * * *}")
    @SchedulerLock(name = "scheduledReapLock")
    public void scheduledReap() {
        log.debug("Running outbox reaper");
        OffsetDateTime threshold =
                OffsetDateTime.now(ZoneOffset.UTC).minus(properties.outbox().getLockTimeout());
        outboxEventRepository
                .reapOrphanedEvents(threshold, properties.outbox().getMaxRetries())
                .doOnNext(count -> {
                    if (count > 0) {
                        log.info("Reaped {} orphaned outbox events", count);
                    }
                })
                .doOnError(ex -> log.error("Error occurred while reaping outbox events", ex))
                .onErrorComplete()
                .block(HOUSEKEEPING_TIMEOUT);
    }
}
