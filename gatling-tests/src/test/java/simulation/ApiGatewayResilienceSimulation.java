package simulation;

import static config.Configuration.BURST_USERS_PER_SEC;
import static config.Configuration.RAMP_DURATION_SECONDS;
import static config.Configuration.SLA_GATEWAY_P99_MS;
import static config.Configuration.TEST_DURATION_SECONDS;
import static data.Feeders.enhancedProductFeeder;
import static io.gatling.javaapi.core.CoreDsl.constantUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.details;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.global;
import static io.gatling.javaapi.core.CoreDsl.rampUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.randomSwitch;
import static io.gatling.javaapi.core.CoreDsl.repeat;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

import io.gatling.javaapi.core.Assertion;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.Choice;
import io.gatling.javaapi.core.ScenarioBuilder;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import scenarios.ScenarioBuilders;

/**
 * This simulation tests API Gateway resilience patterns like circuit breakers and rate limiting. It
 * identifies breaking points in the system by generating targeted load patterns.
 */
public class ApiGatewayResilienceSimulation extends BaseLoadSimulation {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(ApiGatewayResilienceSimulation.class);

    private static final Duration RAMP_DURATION = Duration.ofSeconds(RAMP_DURATION_SECONDS);
    private static final Duration SUSTAIN_DURATION = Duration.ofSeconds(TEST_DURATION_SECONDS);

    // Derived burst rates
    private static final double RATE_LIMIT_RATE = BURST_USERS_PER_SEC * 0.2;
    private static final double CIRCUIT_BREAKER_RATE = BURST_USERS_PER_SEC * 0.4;
    private static final double MIXED_LOAD_RATE = (double) BURST_USERS_PER_SEC;

    // Counter to track rate limiting responses
    private final AtomicInteger rateLimitedCount = new AtomicInteger(0);
    private final AtomicInteger serviceUnavailableCount = new AtomicInteger(0);

    // Define a rapid-fire request chain to trigger rate limiting
    private final ChainBuilder rapidRequests =
            repeat(5)
                    .on(
                            exec(session -> session.remove("status"))
                                    .exec(
                                            http("Rapid catalog request")
                                                    .get("/catalog-service/api/catalog")
                                                    .check(
                                                            status().saveAs("status"),
                                                            status().in(200, 429, 503)))
                                    .exec(session -> {
                                        String statusStr = session.getString("status");
                                        if (statusStr != null) {
                                            int status = Integer.parseInt(statusStr);
                                            if (status == 429) {
                                                rateLimitedCount.incrementAndGet();
                                            } else if (status == 503) {
                                                serviceUnavailableCount.incrementAndGet();
                                            }
                                        }
                                        return session;
                                    })
                                    .pause(Duration.ofMillis(100)));

    // Define a chain to test circuit breaker on error responses
    private final ChainBuilder errorTriggeringRequests =
            exec(session -> session.remove("errorStatus"))
                    .exec(
                            http("Trigger error path")
                                    .get("/catalog-service/api/catalog/error")
                                    .check(
                                            status().saveAs("errorStatus"),
                                            status().in(404, 500, 503, 504)))
                    .pause(Duration.ofMillis(200));

    // Define a mixed request pattern using ScenarioBuilders
    private final ChainBuilder mixedRequests =
            randomSwitch()
                    .on(
                            new Choice.WithWeight(30.0, ScenarioBuilders.browseChain()),
                            new Choice.WithWeight(30.0, ScenarioBuilders.getProductChain()),
                            new Choice.WithWeight(20.0, ScenarioBuilders.searchChain()),
                            new Choice.WithWeight(
                                    20.0,
                                    exec(
                                            http("Get inventory")
                                                    .get("/inventory-service/api/inventory/P000001")
                                                    .check(status().is(200)))));

    // Define the scenarios
    private final ScenarioBuilder rateLimitingScenario =
            scenario("API Gateway Rate Limiting Test").exec(rapidRequests);

    private final ScenarioBuilder circuitBreakerScenario =
            scenario("Circuit Breaker Test").exec(errorTriggeringRequests);

    private final ScenarioBuilder mixedLoadScenario =
            scenario("Mixed Gateway Load Test").feed(enhancedProductFeeder()).exec(mixedRequests);

    public ApiGatewayResilienceSimulation() {
        LOGGER.info("Starting ApiGatewayResilienceSimulation with 3-phase injection profile");

        this.setUpSimulation(
                RAMP_DURATION
                        .plus(SUSTAIN_DURATION)
                        .plus(RAMP_DURATION)
                        .plus(Duration.ofMinutes(1)),
                new Assertion[] {
                    // P99 latency SLA across all gateway scenarios
                    global().responseTime().percentile(99).lt(SLA_GATEWAY_P99_MS),
                    // Rate limiting: rapid requests return 429 which is accepted — no timeouts
                    // or 500s allowed
                    details("Rapid catalog request").failedRequests().percent().is(0.0),
                    // Circuit breaker: error-path requests may return 503 — no true failures
                    // allowed
                    details("Trigger error path").failedRequests().percent().is(0.0),
                    // Mixed load: normal browse/search/inventory — must succeed fully
                    details("Browse catalog").failedRequests().percent().is(0.0),
                    details("Get inventory").failedRequests().percent().is(0.0)
                },
                rateLimitingScenario.injectOpen(
                        rampUsersPerSec(0).to(RATE_LIMIT_RATE).during(RAMP_DURATION),
                        constantUsersPerSec(RATE_LIMIT_RATE).during(SUSTAIN_DURATION),
                        rampUsersPerSec(RATE_LIMIT_RATE).to(0).during(RAMP_DURATION)),
                circuitBreakerScenario.injectOpen(
                        rampUsersPerSec(0).to(CIRCUIT_BREAKER_RATE).during(RAMP_DURATION),
                        constantUsersPerSec(CIRCUIT_BREAKER_RATE).during(SUSTAIN_DURATION),
                        rampUsersPerSec(CIRCUIT_BREAKER_RATE).to(0).during(RAMP_DURATION)),
                mixedLoadScenario.injectOpen(
                        rampUsersPerSec(0).to(MIXED_LOAD_RATE).during(RAMP_DURATION),
                        constantUsersPerSec(MIXED_LOAD_RATE).during(SUSTAIN_DURATION),
                        rampUsersPerSec(MIXED_LOAD_RATE).to(0).during(RAMP_DURATION)));
    }

    @Override
    public void after() {
        LOGGER.info(
                "Test completed. Rate limited responses: {}, Service unavailable responses: {}",
                rateLimitedCount.get(),
                serviceUnavailableCount.get());
    }
}
