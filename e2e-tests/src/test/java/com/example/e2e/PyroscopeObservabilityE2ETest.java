/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.e2e;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.example.e2e.config.E2EConfig;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("e2e")
@DisplayName("E2E - Pyroscope Continuous Profiling")
class PyroscopeObservabilityE2ETest {

    @Test
    @DisplayName("Pyroscope /ready endpoint should return 200 OK")
    void shouldReportReadyWhenConfigured() {
        String pyroscopeUrl = E2EConfig.getPyroscopeUrl();
        assumeTrue(
                pyroscopeUrl != null && !pyroscopeUrl.isBlank(),
                "Skipping Pyroscope E2E check: set -Dpyroscope.url or PYROSCOPE_URL to enable");

        // Pyroscope 2.x can wait for the metastore (15s), ingester (15s), and segment
        // writer (30s) in sequence, starting each grace period on its first check.
        await("Pyroscope /ready")
                .atMost(Duration.ofSeconds(90))
                .pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    Response response = given().baseUri(pyroscopeUrl).when().get("/ready");
                    String body = response.asString();
                    assertThat(response.statusCode())
                            .as("Pyroscope /ready status (body: %s)", body)
                            .isEqualTo(200);
                    assertThat(body.toLowerCase(Locale.ROOT)).contains("ready");
                });
    }

    @Test
    @DisplayName("Pyroscope LabelValues endpoint should be queryable for service_name")
    void shouldReturnServiceNameLabelValues() {
        String pyroscopeUrl = E2EConfig.getPyroscopeUrl();
        assumeTrue(
                pyroscopeUrl != null && !pyroscopeUrl.isBlank(),
                "Skipping Pyroscope E2E check: set -Dpyroscope.url or PYROSCOPE_URL to enable");

        given().baseUri(pyroscopeUrl)
                .contentType(ContentType.JSON)
                .body(Map.of("name", "service_name"))
                .when()
                .post("/querier.v1.QuerierService/LabelValues")
                .then()
                .statusCode(200);
    }
}
