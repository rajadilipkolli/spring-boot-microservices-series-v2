/* Licensed under Apache-2.0 2026 */
package com.example.configserver;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class CatalogServiceConfigValidationTest {

    @Test
    void catalogServiceDefaultAndDockerConfigsPreserveExpectedSettings() throws IOException {
        String catalogYml = readClasspath("config-repository/catalog-service.yml");
        assertThat(catalogYml)
                .contains("getInventoryByProductCodes:")
                .contains("slidingWindowSize: 20")
                .contains("limitForPeriod: 50")
                .contains("timeoutDuration: 5s")
                .doesNotContain("includeParameterValues=true")
                .doesNotContain("include-parameter-values: true");

        Properties dockerProps = new Properties();
        try (InputStream in =
                new ClassPathResource("config-repository/catalog-service-docker.properties")
                        .getInputStream()) {
            dockerProps.load(in);
        }
        assertThat(dockerProps.getProperty("application.inventory-service-url"))
                .isEqualTo("http://inventory-service:18181/inventory-service");
        assertThat(dockerProps.getProperty("spring.r2dbc.url")).startsWith("r2dbc:postgresql://");
        assertThat(dockerProps.getProperty("management.observations.r2dbc.includeParameterValues"))
                .isNull();
    }

    private String readClasspath(String path) throws IOException {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
