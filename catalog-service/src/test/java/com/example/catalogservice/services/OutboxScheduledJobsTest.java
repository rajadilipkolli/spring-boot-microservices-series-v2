/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.catalogservice.config.ApplicationProperties;
import com.example.catalogservice.entities.OutboxEvent;
import com.example.catalogservice.entities.OutboxEventStatus;
import com.example.catalogservice.kafka.CatalogKafkaProducerService;
import com.example.catalogservice.repositories.OutboxEventRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

class OutboxScheduledJobsTest {

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    /**
     * Verifies that publishing waits for completion and releases its guard so the next run can
     * claim events.
     *
     * @throws Exception if waiting for the scheduled job fails
     */
    @Test
    void publishWaitsForCompletionAndAllowsTheNextRun() throws Exception {
        Sinks.Many<OutboxEvent> work = Sinks.many().unicast().onBackpressureBuffer();
        CountDownLatch subscribed = new CountDownLatch(1);
        when(repository.claimPendingEvents(anyInt()))
                .thenReturn(work.asFlux().doOnSubscribe(ignored -> subscribed.countDown()));
        ApplicationProperties properties =
                new ApplicationProperties("http://localhost:8082", null, null, null);
        OutboxPublisherService publisher =
                new OutboxPublisherService(
                        repository, mock(CatalogKafkaProducerService.class), properties, registry);

        assertWaits(publisher::scheduledPublish, subscribed, () -> work.tryEmitComplete());
        when(repository.claimPendingEvents(anyInt())).thenReturn(Flux.empty());
        publisher.scheduledPublish();
        verify(repository, times(2)).claimPendingEvents(100);
    }

    /**
     * Verifies that the scheduled reaper waits for the repository operation to complete.
     *
     * @throws Exception if waiting for the scheduled job fails
     */
    @Test
    void reaperWaitsForCompletion() throws Exception {
        ApplicationProperties.Outbox outbox = new ApplicationProperties.Outbox();
        outbox.setLockTimeout(Duration.ofMinutes(5));
        ApplicationProperties properties =
                new ApplicationProperties("http://localhost:8082", null, null, outbox);
        Sinks.One<Long> work = Sinks.one();
        CountDownLatch subscribed = new CountDownLatch(1);
        when(repository.reapOrphanedEvents(any(), anyInt()))
                .thenReturn(work.asMono().doOnSubscribe(ignored -> subscribed.countDown()));
        OutboxHousekeepingService housekeeping =
                new OutboxHousekeepingService(repository, properties, registry, 7, 30);
        assertWaits(housekeeping::scheduledReap, subscribed, () -> work.tryEmitValue(1L));
    }

    @Test
    void metricsWaitForTheLastQuery() throws Exception {
        ApplicationProperties properties =
                new ApplicationProperties("http://localhost:8082", null, null, null);
        Sinks.One<Long> work = Sinks.one();
        CountDownLatch subscribed = new CountDownLatch(1);
        when(repository.countByStatus(OutboxEventStatus.PENDING)).thenReturn(Mono.just(1L));
        when(repository.countByStatus(OutboxEventStatus.PUBLISHED)).thenReturn(Mono.just(2L));
        when(repository.countByStatus(OutboxEventStatus.FAILED))
                .thenReturn(work.asMono().doOnSubscribe(ignored -> subscribed.countDown()));
        OutboxHousekeepingService housekeeping =
                new OutboxHousekeepingService(repository, properties, registry, 7, 30);
        assertWaits(housekeeping::updateMetrics, subscribed, () -> work.tryEmitValue(3L));
        assertThat(registry.get("outbox.events.failed").gauge().value()).isEqualTo(3);
    }

    @Test
    void cleanupWaitsForDeletion() throws Exception {
        ApplicationProperties properties =
                new ApplicationProperties("http://localhost:8082", null, null, null);
        Sinks.One<Integer> work = Sinks.one();
        CountDownLatch subscribed = new CountDownLatch(1);
        when(repository.deleteAllByStatusAndCreatedAtBefore(any(), any()))
                .thenReturn(work.asMono().doOnSubscribe(ignored -> subscribed.countDown()));
        OutboxHousekeepingService housekeeping =
                new OutboxHousekeepingService(repository, properties, registry, 7, 30);
        assertWaits(housekeeping::cleanupPublishedEvents, subscribed, () -> work.tryEmitValue(2));
    }

    @Test
    void cleanupFailedWaitsForDeletion() throws Exception {
        ApplicationProperties properties =
                new ApplicationProperties("http://localhost:8082", null, null, null);
        Sinks.One<Integer> work = Sinks.one();
        CountDownLatch subscribed = new CountDownLatch(1);
        when(repository.deleteAllByStatusAndProcessedAtBefore(any(), any()))
                .thenReturn(work.asMono().doOnSubscribe(ignored -> subscribed.countDown()));
        OutboxHousekeepingService housekeeping =
                new OutboxHousekeepingService(repository, properties, registry, 7, 30);
        assertWaits(housekeeping::cleanupFailedEvents, subscribed, () -> work.tryEmitValue(2));
    }

    private void assertWaits(Runnable job, CountDownLatch subscribed, Runnable complete)
            throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        var future = executor.submit(job);
        try {
            try {
                assertThat(subscribed.await(5, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> future.get(100, TimeUnit.MILLISECONDS))
                        .isInstanceOf(TimeoutException.class);
            } finally {
                complete.run();
            }
            future.get(5, TimeUnit.SECONDS);
        } finally {
            future.cancel(true);
            executor.shutdownNow();
        }
    }
}
