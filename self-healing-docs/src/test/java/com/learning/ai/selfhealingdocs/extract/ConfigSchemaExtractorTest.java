/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.extract;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigSchemaExtractorTest {

    private final ConfigSchemaExtractor extractor = new ConfigSchemaExtractor();

    @Test
    void shouldResolveDefaultsInPrecedenceOrderAndPreserveSources(@TempDir Path tempDir)
            throws IOException {
        Path javaDir = tempDir.resolve("demo-service/src/main/java/com/example/demo");
        Path resDir = tempDir.resolve("demo-service/src/main/resources");
        Files.createDirectories(javaDir);
        Files.createDirectories(resDir);

        Files.writeString(
                javaDir.resolve("DemoProperties.java"),
                """
                package com.example.demo;
                import org.springframework.boot.context.properties.ConfigurationProperties;

                @ConfigurationProperties("demo")
                public class DemoProperties {
                    private int retryAttempts = 3;
                    private String endpointUrl = "http://localhost:8080";
                }
                """);

        Files.writeString(
                javaDir.resolve("DemoClient.java"),
                """
                package com.example.demo;
                import org.springframework.beans.factory.annotation.Value;

                public class DemoClient {
                    @Value("${demo.timeout-ms:1500}")
                    private long timeoutMs;

                    public DemoClient(@Value("${demo.client-name:default-client}") String clientName) {}
                }
                """);

        Files.writeString(
                resDir.resolve("application.yml"),
                """
                demo:
                  retry-attempts: ${DEMO_RETRY_ATTEMPTS:5}
                  endpoint-url: http://prod.internal:9090
                """);

        var result = extractor.extract(tempDir);

        assertThat(result.diagnostics()).isEmpty();

        ConfigPropertyEntry retry =
                result.properties().stream()
                        .filter(p -> "demo.retryattempts".equals(p.canonicalKey()))
                        .findFirst()
                        .orElseThrow();
        assertThat(retry.resolvedDefault()).isEqualTo("5");
        assertThat(retry.sources()).hasSize(3);
        assertThat(retry.consumers()).containsExactly("com.example.demo.DemoProperties");

        ConfigPropertyEntry endpoint =
                result.properties().stream()
                        .filter(p -> "demo.endpointurl".equals(p.canonicalKey()))
                        .findFirst()
                        .orElseThrow();
        assertThat(endpoint.resolvedDefault()).isEqualTo("http://prod.internal:9090");

        ConfigPropertyEntry timeout =
                result.properties().stream()
                        .filter(p -> "demo.timeoutms".equals(p.canonicalKey()))
                        .findFirst()
                        .orElseThrow();
        assertThat(timeout.resolvedDefault()).isEqualTo("1500");

        ConfigPropertyEntry clientName =
                result.properties().stream()
                        .filter(p -> "demo.clientname".equals(p.canonicalKey()))
                        .findFirst()
                        .orElseThrow();
        assertThat(clientName.resolvedDefault()).isEqualTo("default-client");
    }

    @Test
    void shouldSubstitutePlaceholderDefaultsIntoCompletePropertyValue(@TempDir Path tempDir)
            throws IOException {
        Path resDir = tempDir.resolve("demo-service/src/main/resources");
        Files.createDirectories(resDir);

        Files.writeString(
                resDir.resolve("application.yml"),
                """
                server:
                  port: ${PORT:8080}
                demo:
                  service-url: http://${HOST:localhost}:${PORT:8080}/api
                  partial-url: http://${HOST}:${PORT:9090}/api
                  token: ${TOKEN:p@ss$1}
                """);

        var result = extractor.extract(tempDir);

        assertThat(result.diagnostics()).isEmpty();
        assertThat(findByCanonicalKey(result.properties(), "server.port").resolvedDefault())
                .isEqualTo("8080");
        assertThat(findByCanonicalKey(result.properties(), "demo.serviceurl").resolvedDefault())
                .isEqualTo("http://localhost:8080/api");
        assertThat(findByCanonicalKey(result.properties(), "demo.partialurl").resolvedDefault())
                .isEqualTo("http://${HOST}:9090/api");
        assertThat(findByCanonicalKey(result.properties(), "demo.token").resolvedDefault())
                .isEqualTo("p@ss$1");

        Files.writeString(
                resDir.resolve("application.yml"),
                """
                server:
                  port: ${PORT:8080}
                demo:
                  service-url: http://${HOST:localhost}:${PORT:9090}/api
                """);

        var updated = extractor.extract(tempDir);
        assertThat(findByCanonicalKey(updated.properties(), "demo.serviceurl").resolvedDefault())
                .isEqualTo("http://localhost:9090/api");
    }

    private static ConfigPropertyEntry findByCanonicalKey(
            List<ConfigPropertyEntry> properties, String canonicalKey) {
        return properties.stream()
                .filter(p -> canonicalKey.equals(p.canonicalKey()))
                .findFirst()
                .orElseThrow();
    }
}
