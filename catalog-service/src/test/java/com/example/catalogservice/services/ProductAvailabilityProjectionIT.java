/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.services;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.catalogservice.common.AbstractIntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import reactor.test.StepVerifier;

class ProductAvailabilityProjectionIT extends AbstractIntegrationTest {

    @Autowired private ProductAvailabilityProjection projection;

    @BeforeEach
    void setUp() {
        redisOps.delete("catalog:availability:tenant-a", "catalog:availability:tenant-b")
                .block();
    }

    @Test
    void shouldRoundTripAvailabilityAndIsolateTenants() {
        StepVerifier.create(projection.updateAvailability("tenant-a", "P100", 10))
                .verifyComplete();
        StepVerifier.create(projection.updateAvailability("tenant-a", "P200", 0))
                .verifyComplete();
        StepVerifier.create(projection.updateAvailability("tenant-b", "P100", 25))
                .verifyComplete();

        StepVerifier.create(
                        projection.getAvailabilityBatch(
                                "tenant-a", List.of("P100", "P200", "P300")))
                .assertNext(result ->
                        assertThat(result)
                                .isEqualTo(Map.of("P100", 10, "P200", 0)))
                .verifyComplete();

        StepVerifier.create(
                        projection.getAvailabilityBatch("tenant-b", List.of("P100", "P200")))
                .assertNext(result -> assertThat(result).isEqualTo(Map.of("P100", 25)))
                .verifyComplete();
    }
}
