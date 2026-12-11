/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.repositories;

import com.example.catalogservice.entities.OutboxEvent;
import com.example.catalogservice.entities.OutboxEventStatus;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Mono;

public interface OutboxEventRepository
        extends ReactiveCrudRepository<OutboxEvent, UUID>, CustomOutboxEventRepository {

    /**
     * Releases expired processing locks and increments retry counts and versions. Events whose new
     * retry count reaches or exceeds the limit are marked failed with an error message and terminal
     * processing time; the rest become pending again.
     *
     * @param threshold the exclusive cutoff for the lock timestamp
     * @param maxRetries the retry count at which an event is marked failed
     * @return the number of updated events; database failures are emitted as errors
     */
    @Query("SELECT reap_catalog_outbox_events(:threshold, :maxRetries)")
    Mono<Long> reapOrphanedEvents(OffsetDateTime threshold, int maxRetries);

    @Query("SELECT count_catalog_outbox_events_by_status(CAST(:status AS text))")
    Mono<Long> countByStatus(OutboxEventStatus status);

    @Query(
            "SELECT delete_catalog_outbox_events_created_before(CAST(:status AS text), :time)")
    Mono<Integer> deleteAllByStatusAndCreatedAtBefore(
            OutboxEventStatus status, OffsetDateTime time);

    /**
     * Deletes events with the supplied status and a terminal processing time strictly before the
     * cutoff. Events without a processing time are retained.
     *
     * @param status the status of events eligible for deletion
     * @param time the exclusive cutoff for terminal processing time
     * @return the number of deleted events; database failures are emitted as errors
     */
    @Query(
            "SELECT delete_catalog_outbox_events_processed_before(CAST(:status AS text), :time)")
    Mono<Integer> deleteAllByStatusAndProcessedAtBefore(
            OutboxEventStatus status, OffsetDateTime time);
}
