package scenarios;

import static config.Configuration.ASYNC_POLL_PAUSE_SECONDS;
import static config.Configuration.MAX_PAUSE_MS;
import static config.Configuration.MIN_PAUSE_MS;
import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.tryMax;
import static io.gatling.javaapi.http.HttpDsl.header;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

import io.gatling.javaapi.core.ChainBuilder;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/** Utility class containing reusable request chains for Gatling simulations. */
public class ScenarioBuilders {

    private static final int INVENTORY_POLL_ATTEMPTS = 8;

    private static Duration randomPause() {
        if (MIN_PAUSE_MS <= 0 && MAX_PAUSE_MS <= 0) {
            return Duration.ZERO;
        }
        long min = Math.max(0, MIN_PAUSE_MS);
        long max = Math.max(min + 1, MAX_PAUSE_MS);
        return Duration.ofMillis(ThreadLocalRandom.current().nextLong(min, max));
    }

    /** Chain to create a new product in the catalog. */
    public static ChainBuilder createProductChain() {
        return exec(http("Create product")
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
                .pause(session -> randomPause());
    }

    /** Chain to retrieve product details by product code. */
    public static ChainBuilder getProductChain() {
        return exec(http("Get product detail")
                        .get("/catalog-service/api/catalog/product-code/#{productCode}")
                        .check(status().is(200)))
                .pause(session -> randomPause());
    }

    /** Waits for Kafka to create inventory, retrying only while the product is missing. */
    public static ChainBuilder waitForInventoryChain() {
        ChainBuilder pollInventory =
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

        return tryMax(INVENTORY_POLL_ATTEMPTS, "inventoryRetryCounter").on(pollInventory);
    }

    /** Chain to update inventory for a product. */
    public static ChainBuilder updateInventoryChain() {
        return exec(http("Update inventory")
                        .put("/inventory-service/api/inventory/product/#{productCode}")
                        .body(
                                StringBody(
                                        """
                                        {
                                          "productCode": "#{productCode}",
                                          "availableQuantity": #{quantity}
                                        }
                                        """))
                        .asJson()
                        .check(status().is(200)))
                .pause(session -> randomPause());
    }

    /** Chain to create a new order. */
    public static ChainBuilder createOrderChain() {
        return exec(http("Place order")
                        .post("/order-service/api/orders")
                        .body(
                                StringBody(
                                        """
                                        {
                                          "customerId": #{customerId},
                                          "deliveryAddress": {
                                            "addressLine1": "#{street}",
                                            "addressLine2": "",
                                            "city": "#{city}",
                                            "state": "TS",
                                            "zipCode": "#{zipCode}",
                                            "country": "#{country}"
                                          },
                                          "items": [
                                            {
                                              "productCode": "#{productCode}",
                                              "quantity": #{quantity},
                                              "productPrice": #{price}
                                            }
                                          ]
                                        }
                                        """))
                        .asJson()
                        .check(status().is(201))
                        .check(jsonPath("$.orderId").saveAs("orderId")))
                .pause(session -> randomPause())
                .doIf(session -> session.contains("orderId"))
                .then(
                        exec(
                                http("Get order status")
                                        .get("/order-service/api/orders/#{orderId}")
                                        .check(status().is(200))))
                .pause(session -> randomPause());
    }

    /** Chain to browse the product catalog, following cursor pagination to the next page. */
    public static ChainBuilder browseChain() {
        return exec(http("Browse catalog")
                        .get("/catalog-service/api/catalog?limit=10")
                        .check(status().is(200))
                        .check(jsonPath("$.nextCursor").optional().saveAs("nextCursor")))
                .pause(session -> randomPause())
                .doIf(session -> session.get("nextCursor") != null)
                .then(
                        exec(
                                http("Browse catalog")
                                        .get(
                                                "/catalog-service/api/catalog?limit=10&cursor=#{nextCursor}")
                                        .check(status().is(200))))
                .pause(session -> randomPause());
    }

    /** Chain to search for products. */
    public static ChainBuilder searchChain() {
        return exec(http("Search products")
                        .httpRequest("QUERY", "/catalog-service/api/catalog/search?term=product")
                        .check(status().is(200)))
                .pause(session -> randomPause());
    }
}
