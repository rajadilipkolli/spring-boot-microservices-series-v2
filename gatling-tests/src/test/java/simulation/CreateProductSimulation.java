package simulation;

import static config.Configuration.ASYNC_POLL_PAUSE_SECONDS;
import static config.Configuration.CONSTANT_USERS;
import static config.Configuration.MAX_PAUSE_MS;
import static config.Configuration.MIN_PAUSE_MS;
import static config.Configuration.RAMP_DURATION_SECONDS;
import static config.Configuration.SLA_MEAN_MS;
import static config.Configuration.SLA_P95_MS;
import static config.Configuration.SLA_P99_MS;
import static config.Configuration.TEST_DURATION_SECONDS;
import static data.Feeders.enhancedProductFeeder;
import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.core.CoreDsl.constantUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.rampUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.core.CoreDsl.slo;
import static io.gatling.javaapi.core.CoreDsl.tryMax;
import static io.gatling.javaapi.http.HttpDsl.header;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Slo;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Performance test simulation for the product creation flow across multiple microservices. This
 * test validates the end-to-end process of creating products, updating inventory, and creating
 * orders.
 */
public class CreateProductSimulation extends BaseLoadSimulation {

    private static final Logger LOGGER = LoggerFactory.getLogger(CreateProductSimulation.class);

    private static final int INVENTORY_POLL_ATTEMPTS = 8;

    private static Duration randomPause() {
        if (MIN_PAUSE_MS <= 0 && MAX_PAUSE_MS <= 0) {
            return Duration.ZERO;
        }
        long min = Math.max(0, MIN_PAUSE_MS);
        long max = Math.max(min + 1, MAX_PAUSE_MS);
        return Duration.ofMillis(ThreadLocalRandom.current().nextLong(min, max));
    }

    // Breaking down the test flow into reusable components for better readability and
    // maintainability
    private final ChainBuilder createProduct =
            exec(http("Create product")
                            .post("/catalog-service/api/catalog")
                            .body(
                                    StringBody(
                                            """
                                            {
                                              "productCode": "#{productCode}",
                                              "productName": "#{productName}",
                                              "price": #{price},
                                              "description": "Performance test product"
                                            }
                                            """))
                            .asJson()
                            .check(status().is(201))
                            .check(header("location").saveAs("productLocation")))
                    .exec(session -> {
                        LOGGER.debug(
                                "Created product at: {}", session.getString("productLocation"));
                        return session;
                    });

    private final ChainBuilder getProduct =
            exec(
                    http("Get created product")
                            .get(session ->
                                    "/catalog-service" + session.getString("productLocation"))
                            .check(status().is(200))
                            .check(
                                    jsonPath("$.productCode")
                                            .is(session -> session.getString("productCode"))));

    private final ChainBuilder pollInventory =
            pause(Duration.ofSeconds(ASYNC_POLL_PAUSE_SECONDS))
                    .exec(session -> session.remove("inventoryStatus"))
                    .exec(
                            http("Get product inventory")
                                    .get("/inventory-service/api/inventory/#{productCode}")
                                    .check(status().in(200, 404).saveAs("inventoryStatus"))
                                    // A 404 on the last attempt is a workflow failure.
                                    .checkIf(session ->
                                            session.getInt("inventoryRetryCounter")
                                                    == INVENTORY_POLL_ATTEMPTS - 1)
                                    .then(status().is(200))
                                    .checkIf(session ->
                                            session.contains("inventoryStatus")
                                                    && session.getInt("inventoryStatus") == 200)
                                    .then(
                                            jsonPath("$.id").exists(),
                                            jsonPath("$.availableQuantity").exists()))
                    .exitHereIfFailed()
                    .doIf(session -> session.getInt("inventoryStatus") == 404)
                    .then(exec(session -> session.markAsFailed()));

    // Retry while Kafka catches up. Gateway errors exit the user immediately so an
    // inventory outage does not multiply traffic.
    private final ChainBuilder getInventory =
            tryMax(INVENTORY_POLL_ATTEMPTS, "inventoryRetryCounter")
                    .on(pollInventory)
                    .exec(session ->
                            session.set(
                                    "newAvailableQuantity",
                                    ThreadLocalRandom.current().nextInt(100, 1000)));

    private final ChainBuilder updateInventory =
            exec(http("Update inventory")
                            .put("/inventory-service/api/inventory/product/#{productCode}")
                            .body(
                                    StringBody(
                                            """
                                            {
                                              "productCode": "#{productCode}",
                                              "availableQuantity": #{newAvailableQuantity}
                                            }
                                            """))
                            .asJson()
                            .check(status().is(200)))
                    .exec(session -> {
                        LOGGER.debug(
                                "Updated inventory for product: {}",
                                session.getString("productCode"));
                        return session;
                    });

    private final ChainBuilder createOrder =
            exec(http("Create order with product")
                            .post("/order-service/api/orders")
                            .body(
                                    StringBody(
                                            """
                                            {
                                              "customerId": #{customerId},
                                              "items": [
                                                {
                                                  "productCode": "#{productCode}",
                                                  "quantity": #{quantity},
                                                  "productPrice": #{price}
                                                }
                                              ],
                                              "deliveryAddress": {
                                                "addressLine1": "123 Performance Test St",
                                                "addressLine2": "Suite 456",
                                                "city": "Test City",
                                                "state": "TS",
                                                "zipCode": "12345",
                                                "country": "Test Country"
                                              }
                                            }
                                            """))
                            .asJson()
                            .check(status().is(201))
                            .check(header("location").saveAs("orderLocation")))
                    .exec(session -> {
                        LOGGER.debug("Created order at: {}", session.getString("orderLocation"));
                        return session;
                    });

    // Main scenario combining all steps
    private final ScenarioBuilder productWorkflow =
            scenario("E2E Product Creation Workflow")
                    .feed(enhancedProductFeeder())
                    .exec(assignTenantCustomer())
                    .exec(session -> {
                        LOGGER.info(">>> Starting Workflow for user: {}", session.userId());
                        return session;
                    })
                    .exec(createProduct)
                    .exitHereIfFailed()
                    .pause(_ -> randomPause())
                    // Product reads enrich stock availability through inventory-service, so wait
                    // for the asynchronous ProductCreated event before reading the product.
                    .exec(getInventory)
                    .exitHereIfFailed()
                    .exec(getProduct)
                    .pause(_ -> randomPause())
                    .exitHereIfFailed()
                    .exec(updateInventory)
                    .exitHereIfFailed()
                    .pause(_ -> randomPause())
                    .exec(createOrder)
                    .exec(session -> {
                        LOGGER.info(">>> Finished Workflow for user: {}", session.userId());
                        return session;
                    });

    /** Simulation setup with configurable load profile */
    public CreateProductSimulation() {

        int targetRate = CONSTANT_USERS;
        Duration rampDuration = Duration.ofSeconds(RAMP_DURATION_SECONDS);
        Duration steadyStateDuration = Duration.ofSeconds(TEST_DURATION_SECONDS);

        // Global assertions to validate overall service performance
        this.setUpSimulation(
                rampDuration
                        .plus(steadyStateDuration)
                        .plus(rampDuration)
                        .plus(Duration.ofMinutes(1)),
                new Slo[] {
                    // Add global performance SLA SLOs
                    slo.requests().responseTime().mean().lt(SLA_MEAN_MS), // Mean response time
                    slo.requests().responseTime().percentile(95).lt(SLA_P95_MS), // 95% of responses
                    slo.requests().responseTime().percentile(99).lt(SLA_P99_MS), // 99% of responses
                    slo.requests().successRatio().gt(95.0), // More than 95% success
                    slo.requests().errorRatio().lt(5.0), // Less than 5% failed requests
                    // Request-specific SLOs for detailed metrics
                    slo.request("Create product").responseTime().mean().lt(1000),
                    slo.request("Create product").successRatio().gt(90.0),
                    slo.request("Create order with product").responseTime().mean().lt(10000),
                    slo.request("Update inventory").responseTime().mean().lt(800)
                },
                productWorkflow.injectOpen(
                        rampUsersPerSec(0).to(targetRate).during(rampDuration),
                        constantUsersPerSec(targetRate).during(steadyStateDuration),
                        rampUsersPerSec(targetRate).to(0).during(rampDuration)));
    }
}
