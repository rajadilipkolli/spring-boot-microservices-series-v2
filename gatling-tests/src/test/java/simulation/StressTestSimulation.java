package simulation;

import static config.Configuration.CONSTANT_USERS;
import static config.Configuration.RAMP_DURATION_SECONDS;
import static config.Configuration.SLA_MAX_ERROR_PERCENT;
import static config.Configuration.SLA_MIN_SUCCESS_PERCENT;
import static config.Configuration.SLA_P95_MS;
import static config.Configuration.SLA_STRESS_MEAN_MS;
import static config.Configuration.SLA_STRESS_P95_MS;
import static config.Configuration.SLA_STRESS_P99_MS;
import static config.Configuration.TEST_DURATION_SECONDS;
import static data.Feeders.productCreationFeeder;
import static io.gatling.javaapi.core.CoreDsl.constantUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.rampUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.core.CoreDsl.slo;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

import io.gatling.javaapi.core.Choice;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Slo;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import scenarios.ScenarioBuilders;

/**
 * A high-load simulation focused on stress testing the microservices architecture with realistic
 * traffic patterns and gradually increasing load.
 */
public class StressTestSimulation extends BaseLoadSimulation {

    private static final Logger LOGGER = LoggerFactory.getLogger(StressTestSimulation.class);

    // Stress test specific configuration - balanced for sustainable load
    private static final int MAX_USERS = CONSTANT_USERS;
    private static final int PLATEAU_DURATION_SECONDS = TEST_DURATION_SECONDS;

    // SLOs configuration
    private Slo[] getDefaultSlos() {
        return new Slo[] {
            // Global performance SLOs
            slo.requests().responseTime().mean().lt(SLA_STRESS_MEAN_MS),
            slo.requests().responseTime().percentile(95).lt(SLA_STRESS_P95_MS),
            slo.requests().responseTime().percentile(99).lt(SLA_STRESS_P99_MS),
            slo.requests().errorRatio().lt(SLA_MAX_ERROR_PERCENT),

            // Order flow SLOs
            slo.request("Place order").successRatio().gt(SLA_MIN_SUCCESS_PERCENT),
            slo.request("Place order").responseTime().percentile(95).lt(SLA_STRESS_P95_MS),
            slo.request("Get order status").successRatio().gt(SLA_MIN_SUCCESS_PERCENT),
            slo.request("Get order status").responseTime().percentile(95).lt(SLA_STRESS_P95_MS),

            // Catalog and search SLOs
            slo.request("Browse catalog").successRatio().gt(SLA_MIN_SUCCESS_PERCENT),
            slo.request("Browse catalog").responseTime().percentile(95).lt(SLA_P95_MS),
            slo.request("Search products").successRatio().gt(SLA_MIN_SUCCESS_PERCENT),
            slo.request("Search products").responseTime().percentile(95).lt(SLA_P95_MS),

            // Product creation, detail and inventory SLOs
            slo.request("Create product").successRatio().gt(SLA_MIN_SUCCESS_PERCENT),
            slo.request("Create product").responseTime().percentile(95).lt(SLA_STRESS_P95_MS),
            slo.request("Get product detail").successRatio().gt(SLA_MIN_SUCCESS_PERCENT),
            slo.request("Get product detail").responseTime().percentile(95).lt(SLA_P95_MS),
            slo.request("Update inventory").successRatio().gt(SLA_MIN_SUCCESS_PERCENT),
            slo.request("Update inventory").responseTime().percentile(95).lt(SLA_P95_MS)
        };
    }

    // Set up the simulation
    public StressTestSimulation() {
        LOGGER.info("Starting StressTestSimulation with 3-phase injection profile");

        // Initialize main load test scenario (85% reads/light flow, 15% full order write flow)
        ScenarioBuilder mainLoadScenario =
                scenario("Main Load Test")
                        .feed(productCreationFeeder())
                        .exec(assignTenantCustomer())
                        .randomSwitch()
                        .on(
                                new Choice.WithWeight(40.0, ScenarioBuilders.browseChain()),
                                new Choice.WithWeight(30.0, ScenarioBuilders.searchChain()),
                                new Choice.WithWeight(
                                        15.0,
                                        exec(session -> session.remove("productCode"))
                                                .exec(
                                                        http("Browse catalog")
                                                                .get(
                                                                        "/catalog-service/api/catalog?limit=10")
                                                                .check(status().is(200))
                                                                .check(
                                                                        jsonPath(
                                                                                        "$.data[*].productCode")
                                                                                .findRandom()
                                                                                .optional()
                                                                                .saveAs(
                                                                                        "productCode")))
                                                .exitHereIfFailed()
                                                .exec(
                                                        doIf(session ->
                                                                        session.contains(
                                                                                "productCode"))
                                                                .then(
                                                                        ScenarioBuilders
                                                                                .getProductChain()))),
                                new Choice.WithWeight(
                                        10.0,
                                        exec(session -> session.remove("productCode"))
                                                .exec(
                                                        http("Browse catalog")
                                                                .get(
                                                                        "/catalog-service/api/catalog?limit=10")
                                                                .check(status().is(200))
                                                                .check(
                                                                        jsonPath(
                                                                                        "$.data[*].productCode")
                                                                                .findRandom()
                                                                                .optional()
                                                                                .saveAs(
                                                                                        "productCode")))
                                                .exitHereIfFailed()
                                                .exec(
                                                        doIf(session ->
                                                                        session.contains(
                                                                                "productCode"))
                                                                .then(
                                                                        ScenarioBuilders
                                                                                .updateInventoryChain()
                                                                                .exitHereIfFailed()
                                                                                .exec(
                                                                                        ScenarioBuilders
                                                                                                .createOrderChain())))),
                                new Choice.WithWeight(
                                        5.0,
                                        ScenarioBuilders.createProductChain()
                                                .exitHereIfFailed()
                                                .exec(ScenarioBuilders.waitForInventoryChain())
                                                .exitHereIfFailed()
                                                .exec(ScenarioBuilders.updateInventoryChain())));

        Duration rampDuration = Duration.ofSeconds(RAMP_DURATION_SECONDS);
        Duration plateauDuration = Duration.ofSeconds(PLATEAU_DURATION_SECONDS);

        this.setUpSimulation(
                rampDuration.plus(plateauDuration).plus(rampDuration).plus(Duration.ofMinutes(1)),
                getDefaultSlos(),
                mainLoadScenario.injectOpen(
                        rampUsersPerSec(1).to(MAX_USERS).during(rampDuration),
                        constantUsersPerSec(MAX_USERS).during(plateauDuration),
                        rampUsersPerSec(MAX_USERS).to(1).during(rampDuration)));
    }
}
