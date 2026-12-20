package simulation;

import static config.Configuration.BASE_URL;
import static config.Configuration.HTTP_PROTOCOL;
import static io.gatling.javaapi.core.CoreDsl.exec;

import config.KeycloakAccessToken;
import data.Feeders;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.PopulationBuilder;
import io.gatling.javaapi.core.Simulation;
import io.gatling.javaapi.core.Slo;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public abstract class BaseLoadSimulation extends Simulation {

    protected record TenantUser(String tenantId, KeycloakAccessToken token) {}

    private static volatile List<TenantUser> activeUsers = List.of();

    protected static ChainBuilder assignTenantCustomer() {
        return exec(session -> {
            List<TenantUser> users = activeUsers;
            if (users.isEmpty()) {
                return session;
            }
            int idx = Math.floorMod(Long.hashCode(session.userId()), users.size());
            String tenantId = users.get(idx).tenantId();
            return session.set("tenantId", tenantId)
                    .set("customerId", Feeders.randomCustomerId(tenantId));
        });
    }

    protected void setUpSimulation(
            Duration maxDuration, Slo[] slos, PopulationBuilder... populationBuilders) {
        List<TenantUser> users = new ArrayList<>();
        users.add(
                new TenantUser(
                        "default",
                        new KeycloakAccessToken(
                                "raja", "RAJA_PASSWORD", "demo-throwaway-raja-pass")));
        users.add(
                new TenantUser(
                        "retail",
                        new KeycloakAccessToken(
                                "retail", "RETAIL_PASSWORD", "demo-throwaway-retail-pass")));
        String webappUrl = System.getenv().getOrDefault("WEBAPP_URL", "http://localhost:8080");
        for (KeycloakAccessToken registeredToken : Feeders.registerPreFlightUsers(webappUrl)) {
            users.add(new TenantUser("default", registeredToken));
        }
        // Pre-flight all tenant tokens and seed customers per tenant before injecting users.
        for (TenantUser user : users) {
            String initialAuth = user.token().authorizationHeader();
            Feeders.ensureCustomersSeeded(BASE_URL, initialAuth, user.tenantId());
        }
        activeUsers = List.copyOf(users);
        setUp(populationBuilders)
                .protocols(
                        HTTP_PROTOCOL.header(
                                "Authorization",
                                session -> {
                                    int idx =
                                            Math.floorMod(
                                                    Long.hashCode(session.userId()), users.size());
                                    return users.get(idx).token().authorizationHeader();
                                }))
                .maxDuration(maxDuration)
                .slos(slos);
    }
}
