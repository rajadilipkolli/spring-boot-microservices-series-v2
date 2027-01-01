package data;

import static io.gatling.javaapi.core.CoreDsl.csv;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import config.KeycloakAccessToken;
import io.gatling.javaapi.core.FeederBuilder;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Feeders {

    private static final Logger LOGGER = LoggerFactory.getLogger(Feeders.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int PREFLIGHT_REGISTERED_USERS = 10;
    private static final String PREFLIGHT_USER_PASSWORD = "LoadUser@123";
    private static final int TARGET_CUSTOMER_COUNT = 1000;
    private static final int MAX_CONSECUTIVE_TRANSPORT_FAILURES = 3;
    private static final Map<String, List<String>> CUSTOMER_IDS_BY_TENANT =
            new ConcurrentHashMap<>();
    private static final String RUN_ID = Long.toString(System.currentTimeMillis(), 36);
    private static final AtomicLong PRODUCT_SEQ = new AtomicLong();
    private static final String[] PRODUCT_NAME_PREFIXES = {
        "Alpha", "Beta", "Cobalt", "Delta", "Echo", "Falcon", "Granite", "Harbor", "Indigo",
        "Juniper", "Kestrel", "Lumen", "Marble", "Nova", "Onyx", "Prism", "Quartz", "Ridge",
        "Solar", "Timber", "Umber", "Vector", "Willow", "Xenon", "Yonder", "Zenith"
    };

    public static synchronized List<KeycloakAccessToken> registerPreFlightUsers(String webappUrl) {
        String normalizedBase = webappUrl.replaceAll("/+$", "");
        HttpClient client =
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(10))
                        .cookieHandler(new CookieManager())
                        .build();
        List<KeycloakAccessToken> registered = new CopyOnWriteArrayList<>();

        for (int i = 1; i <= PREFLIGHT_REGISTERED_USERS; i++) {
            String username = "loaduser" + i;
            String payload =
                    """
                    {
                      "username": "%s",
                      "email": "%s@example.com",
                      "firstName": "Load",
                      "lastName": "User%d",
                      "password": "%s",
                      "phone": %d,
                      "addressLine1": "123 Load Test St",
                      "addressLine2": "Apt %d",
                      "city": "Test City",
                      "state": "CA",
                      "zipCode": "94105",
                      "country": "USA"
                    }
                    """
                            .formatted(
                                    username,
                                    username,
                                    i,
                                    PREFLIGHT_USER_PASSWORD,
                                    5550100000L + i,
                                    i);
            try {
                HttpRequest pageRequest =
                        HttpRequest.newBuilder(URI.create(normalizedBase + "/registration"))
                                .timeout(Duration.ofSeconds(15))
                                .GET()
                                .build();
                HttpResponse<String> page =
                        client.send(pageRequest, HttpResponse.BodyHandlers.ofString());
                if (page.statusCode() != 200) {
                    throw new IOException("Registration page returned HTTP " + page.statusCode());
                }
                // Use the rendered token just as registration.js does; the cookie alone is
                // insufficient.
                String csrfHeader = registrationMetaContent(page.body(), "_csrf_header");
                String csrfToken = registrationMetaContent(page.body(), "_csrf");
                HttpRequest req =
                        HttpRequest.newBuilder(URI.create(normalizedBase + "/api/register"))
                                .timeout(Duration.ofSeconds(15))
                                .header("Content-Type", "application/json")
                                .header(csrfHeader, csrfToken)
                                .POST(HttpRequest.BodyPublishers.ofString(payload))
                                .build();
                HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200
                        || resp.statusCode() == 201
                        || resp.statusCode() == 409) {
                    KeycloakAccessToken token =
                            new KeycloakAccessToken(
                                    username, "LOAD_USER_PASSWORD", PREFLIGHT_USER_PASSWORD);
                    token.authorizationHeader();
                    registered.add(token);
                } else {
                    LOGGER.warn(
                            "Pre-flight registration for {} returned HTTP {}",
                            username,
                            resp.statusCode());
                }
            } catch (Exception e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                    break;
                }
                LOGGER.warn(
                        "Skipping pre-flight registered user {} ({}): {}",
                        username,
                        normalizedBase,
                        e.getMessage());
            }
        }
        LOGGER.info(
                "Pre-flight registration pool ready: {}/{} users authenticated",
                registered.size(),
                PREFLIGHT_REGISTERED_USERS);
        return registered;
    }

    private static String registrationMetaContent(String page, String name) throws IOException {
        var meta =
                Pattern.compile("<meta\\s+name=\"" + name + "\"\\s+content=\"([^\"]+)\"")
                        .matcher(page);
        if (!meta.find()) {
            throw new IOException("Registration page is missing the " + name + " meta tag");
        }
        return meta.group(1);
    }

    public static synchronized void ensureCustomersSeeded(String baseUrl, String authHeader) {
        ensureCustomersSeeded(baseUrl, authHeader, "default");
    }

    public static synchronized void ensureCustomersSeeded(
            String baseUrl, String authHeader, String tenantId) {
        List<String> CUSTOMER_IDS =
                CUSTOMER_IDS_BY_TENANT.computeIfAbsent(
                        tenantId, ignored -> new CopyOnWriteArrayList<>());
        if (CUSTOMER_IDS.size() >= TARGET_CUSTOMER_COUNT) {
            return;
        }
        String normalizedBase = baseUrl.replaceAll("/+$", "");
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

        // Reuse existing customers first so repeat runs don't hit duplicate-email conflicts.
        try {
            HttpRequest listReq =
                    HttpRequest.newBuilder(
                                    URI.create(
                                            normalizedBase
                                                    + "/payment-service/api/customers?pageSize="
                                                    + TARGET_CUSTOMER_COUNT))
                            .timeout(Duration.ofSeconds(15))
                            .header("Authorization", authHeader)
                            .GET()
                            .build();
            HttpResponse<String> listResp =
                    client.send(listReq, HttpResponse.BodyHandlers.ofString());
            if (listResp.statusCode() == 200) {
                JsonNode data = JSON.readTree(listResp.body()).path("data");
                if (data.isArray()) {
                    for (JsonNode node : data) {
                        String id = node.path("customerId").asText("");
                        if (!id.isBlank() && !CUSTOMER_IDS.contains(id)) {
                            CUSTOMER_IDS.add(id);
                        }
                    }
                }
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            LOGGER.warn("Could not list existing customers before seeding: {}", e.getMessage());
        }

        int created = 0;
        int consecutiveTransportFailures = 0;
        for (int i = 1;
                CUSTOMER_IDS.size() < TARGET_CUSTOMER_COUNT && i <= TARGET_CUSTOMER_COUNT * 2;
                i++) {
            String payload =
                    """
                    {
                      "name": "Gatling Customer %d",
                      "email": "gatling-customer-%d@example.com",
                      "phone": "+1-555-%04d",
                      "addressLine1": "123 Load Test St",
                      "addressLine2": "Suite %d",
                      "city": "Test City",
                      "state": "CA",
                      "zipCode": "94105",
                      "country": "USA",
                      "amountAvailable": 100000.00
                    }
                    """
                            .formatted(i, i, i % 10000, i);
            try {
                HttpRequest createReq =
                        HttpRequest.newBuilder(
                                        URI.create(
                                                normalizedBase + "/payment-service/api/customers"))
                                .timeout(Duration.ofSeconds(10))
                                .header("Authorization", authHeader)
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString(payload))
                                .build();
                HttpResponse<String> createResp =
                        client.send(createReq, HttpResponse.BodyHandlers.ofString());
                // Any HTTP response, including a duplicate, ends a streak of transport failures.
                consecutiveTransportFailures = 0;
                if (createResp.statusCode() == 201) {
                    String id = JSON.readTree(createResp.body()).path("customerId").asText("");
                    if (!id.isBlank() && !CUSTOMER_IDS.contains(id)) {
                        CUSTOMER_IDS.add(id);
                        created++;
                    }
                }
            } catch (JsonProcessingException e) {
                LOGGER.warn("Could not read the creation response for customer #{}", i);
            } catch (IOException e) {
                if (++consecutiveTransportFailures >= MAX_CONSECUTIVE_TRANSPORT_FAILURES) {
                    throw new IllegalStateException(
                            "Customer seeding for tenant '%s' failed after %d consecutive transport failures. Check that the API gateway at %s and the payment service are reachable."
                                    .formatted(
                                            tenantId, consecutiveTransportFailures, normalizedBase),
                            e);
                }
                LOGGER.warn("Failed to seed customer #{}: {}", i, e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        LOGGER.info(
                "Customer pool ready: {} total in memory ({} newly created)",
                CUSTOMER_IDS.size(),
                created);
    }

    public static String randomCustomerId(String tenantId) {
        List<String> ids = CUSTOMER_IDS_BY_TENANT.get(tenantId);
        if (ids != null && !ids.isEmpty()) {
            return ids.get(ThreadLocalRandom.current().nextInt(ids.size()));
        }
        return String.valueOf(ThreadLocalRandom.current().nextInt(101, 106));
    }

    public static FeederBuilder<Object> productCreationFeeder() {
        return csv("data/products.csv")
                .random()
                .transform((key, value) -> {
                    if ("productCode".equals(key)) {
                        String prefix =
                                PRODUCT_NAME_PREFIXES[
                                        ThreadLocalRandom.current()
                                                .nextInt(PRODUCT_NAME_PREFIXES.length)]
                                        .toUpperCase();
                        return prefix
                                + "-"
                                + value
                                + "-"
                                + RUN_ID
                                + "-"
                                + PRODUCT_SEQ.incrementAndGet();
                    }
                    if ("productName".equals(key)) {
                        String prefix =
                                PRODUCT_NAME_PREFIXES[
                                        ThreadLocalRandom.current()
                                                .nextInt(PRODUCT_NAME_PREFIXES.length)];
                        return prefix + " " + value;
                    }
                    if (!"customerId".equals(key)) {
                        return value;
                    }
                    return randomCustomerId("default");
                });
    }

    /** Feeder for valid product data used in resilience scenarios. */
    public static FeederBuilder<String> validProductFeeder() {
        return csv("data/products.csv").random();
    }

    /**
     * Feeder for intentionally invalid product data used in error-handling resilience scenarios.
     * All values violate business constraints (empty code, oversized name, negative price).
     */
    public static Iterator<Map<String, Object>> invalidProductFeeder() {
        return Stream.generate(
                        () -> {
                            Map<String, Object> data = new HashMap<>();
                            data.put("productCode", "");
                            data.put(
                                    "productName",
                                    ThreadLocalRandom.current().nextBoolean()
                                            ? ""
                                            : "x".repeat(300));
                            data.put(
                                    "price",
                                    ThreadLocalRandom.current().nextBoolean() ? -50.0 : 0.0);
                            data.put("quantity", -10);
                            return data;
                        })
                .iterator();
    }
}
