/* Licensed under Apache-2.0 2026 */
package com.example.configserver;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

class ApplicationDockerConfigValidationTest {

    private static final String EXPECTED_OTLP_ENDPOINT =
            "${OTEL_EXPORTER_OTLP_ENDPOINT:http://otel-collector:4318}";

    @Test
    void applicationDockerConfigAlignsOtlpEndpointsAndOmitsGrafanaLgtm() throws IOException {
        ClassPathResource resource =
                new ClassPathResource("config-repository/application-docker.yml");

        String rawYaml;
        try (InputStream in = resource.getInputStream()) {
            rawYaml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertThat(rawYaml).doesNotContain("grafana-lgtm");

        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(resource);
        Properties props = yaml.getObject();

        assertThat(props).isNotNull();
        assertThat(props.stringPropertyNames())
                .noneMatch(key -> props.getProperty(key).contains("grafana-lgtm"));
        assertThat(props.getProperty("management.otlp.metrics.export.url"))
                .isEqualTo(EXPECTED_OTLP_ENDPOINT + "/v1/metrics");
        assertThat(props.getProperty("management.otlp.metrics.export.step")).isEqualTo("10s");
        assertThat(props.getProperty("management.opentelemetry.tracing.export.otlp.endpoint"))
                .isEqualTo(EXPECTED_OTLP_ENDPOINT + "/v1/traces");
        assertThat(props.getProperty("management.opentelemetry.logging.export.otlp.endpoint"))
                .isEqualTo(EXPECTED_OTLP_ENDPOINT + "/v1/logs");
        assertThat(props.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://postgresql:5432/appdb");
        assertThat(props.getProperty("eureka.client.service-url.defaultZone"))
                .isEqualTo("http://naming-server:8761/eureka/");
    }
}
