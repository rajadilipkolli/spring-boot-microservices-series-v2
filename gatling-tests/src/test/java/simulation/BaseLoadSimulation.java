package simulation;

import static config.Configuration.HTTP_PROTOCOL;

import config.KeycloakAccessToken;
import io.gatling.javaapi.core.Assertion;
import io.gatling.javaapi.core.PopulationBuilder;
import io.gatling.javaapi.core.Simulation;
import java.time.Duration;

public abstract class BaseLoadSimulation extends Simulation {

    protected void setUpSimulation(
            Duration maxDuration, Assertion[] assertions, PopulationBuilder... populationBuilders) {
        var accessToken = new KeycloakAccessToken();
        // Fail before injecting users if the test realm or client is unavailable.
        accessToken.authorizationHeader();
        setUp(populationBuilders)
                .protocols(
                        HTTP_PROTOCOL.header(
                                "Authorization", session -> accessToken.authorizationHeader()))
                .maxDuration(maxDuration)
                .assertions(assertions);
    }
}
