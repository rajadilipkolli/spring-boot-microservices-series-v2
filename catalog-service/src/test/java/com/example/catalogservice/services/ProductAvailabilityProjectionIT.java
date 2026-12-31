/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.catalogservice.common.AbstractIntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import reactor.test.StepVerifier;

// Fixed-delay outbox jobs can run at startup and write to the shared SQL counter.
@MockitoBean(types = TaskScheduler.class)
class ProductAvailabilityProjectionIT extends AbstractIntegrationTest {

    @Autowired private ProductAvailabilityProjection projection;

    @BeforeEach
    void setUp() {
        redisOps.delete(
                        "catalog:availability:tenant-a",
                        "catalog:availability:tenant-b",
                        "catalog:availability:v2:tenant-a",
                        "catalog:availability:v2:tenant-b")
                .block();
        queryCounter.reset();
    }

    @Test
    void shouldRoundTripAvailabilityAndIsolateTenants() {
        StepVerifier.create(projection.updateAvailability("tenant-a", "P100", 10)).verifyComplete();
        StepVerifier.create(projection.updateAvailability("tenant-a", "P200", 0)).verifyComplete();
        StepVerifier.create(projection.updateAvailability("tenant-b", "P100", 25)).verifyComplete();

        StepVerifier.create(
                        projection.getAvailabilityBatch(
                                "tenant-a", List.of("P100", "P200", "P300")))
                .assertNext(result -> assertThat(result).isEqualTo(Map.of("P100", 10, "P200", 0)))
                .verifyComplete();

        StepVerifier.create(projection.getAvailabilityBatch("tenant-b", List.of("P100", "P200")))
                .assertNext(result -> assertThat(result).isEqualTo(Map.of("P100", 25)))
                .verifyComplete();

        assertThat(queryCounter.selectCount()).isZero();
        assertThat(queryCounter.insertCount()).isZero();
        assertThat(queryCounter.updateCount()).isZero();
        assertThat(queryCounter.deleteCount()).isZero();
    }

    @Test
    void shouldApplyOnlyNewerRevisionsAndPreventReopeningZeroEntries() {
        StepVerifier.create(projection.applyEventAvailability("tenant-a", "P100", 10, 1L))
                .expectNext(true)
                .verifyComplete();
        // Duplicate revision ignored
        StepVerifier.create(projection.applyEventAvailability("tenant-a", "P100", 99, 1L))
                .expectNext(false)
                .verifyComplete();
        // Zero (soft delete or out of stock) accepted at newer revision
        StepVerifier.create(projection.applyEventAvailability("tenant-a", "P100", 0, 2L))
                .expectNext(true)
                .verifyComplete();
        // Older positive event cannot reopen zero entry
        StepVerifier.create(projection.applyEventAvailability("tenant-a", "P100", 50, 1L))
                .expectNext(false)
                .verifyComplete();

        StepVerifier.create(projection.getAvailabilityBatch("tenant-a", List.of("P100"), true))
                .assertNext(result -> assertThat(result).isEqualTo(Map.of("P100", 0)))
                .verifyComplete();
        // Isolated from tenant-b
        StepVerifier.create(projection.getAvailabilityBatch("tenant-b", List.of("P100"), true))
                .assertNext(result -> assertThat(result).isEmpty())
                .verifyComplete();

        assertThat(queryCounter.selectCount()).isZero();
        assertThat(queryCounter.insertCount()).isZero();
        assertThat(queryCounter.updateCount()).isZero();
        assertThat(queryCounter.deleteCount()).isZero();
    }
}
