/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.extract;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import org.junit.jupiter.api.Test;

class JavaCodeExtractorTest {

    private final JavaCodeExtractor extractor = new JavaCodeExtractor();

    @Test
    void shouldExtractJava25EndpointsSecurityParamsAndCliEntryPoint() {
        String source =
                """
                package com.example.demo;

                import org.springframework.boot.CommandLineRunner;
                import org.springframework.security.access.prepost.PreAuthorize;
                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.PathVariable;
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RequestParam;
                import org.springframework.web.bind.annotation.RestController;

                /** Demo controller Javadoc. */
                @RestController
                @RequestMapping("/api/orders")
                @PreAuthorize("hasRole('USER')")
                public class OrderController implements CommandLineRunner {

                    public record OrderView(String id) {}

                    /** Gets an order by id. */
                    @GetMapping("/{id}")
                    public OrderView getOrder(
                            @PathVariable String id,
                            @RequestParam(defaultValue = "false") boolean verbose) {
                        return switch (id) {
                            case String s when !s.isBlank() -> new OrderView(s);
                            default -> new OrderView("unknown");
                        };
                    }

                    public OrderView getOrder(Long numericId) {
                        return new OrderView(String.valueOf(numericId));
                    }

                    @Override
                    public void run(String... args) {}
                }
                """;

        var result =
                extractor.extractFile(
                        "order-service",
                        "order-service/src/main/java/com/example/demo/OrderController.java",
                        source);

        assertThat(result.diagnostics()).isEmpty();
        assertThat(result.artifacts())
                .anySatisfy(a -> {
                    assertThat(a.kind()).isEqualTo(ArtifactKind.ENDPOINT);
                    assertThat(a.httpMethods()).containsExactly("GET");
                    assertThat(a.endpointPaths()).containsExactly("/api/orders/{id}");
                    assertThat(a.securityAnnotations()).anyMatch(s -> s.contains("PreAuthorize"));
                    assertThat(a.requestParameters()).hasSize(2);
                    assertThat(a.javadoc()).contains("Gets an order by id.");
                    assertThat(a.span().startLine()).isGreaterThan(15);
                });

        var methods =
                result.artifacts().stream()
                        .filter(a ->
                                a.kind() == ArtifactKind.ENDPOINT
                                        || a.kind() == ArtifactKind.METHOD)
                        .toList();
        assertThat(methods.stream().map(CodeArtifact::id).distinct().count())
                .isEqualTo(methods.size());
        assertThat(result.artifacts())
                .anyMatch(a -> a.kind() == ArtifactKind.CLI_ENTRYPOINT && a.cliEntryPoint());
    }

    @Test
    void shouldKeepNormalizedFingerprintStableAcrossWhitespaceAndJavadocEdits() {
        String base =
                """
                package com.example.demo;
                public class SampleService {
                    /** Old doc */
                    public String greet(String name) {
                        return "hi " + name;
                    }
                }
                """;
        String reformatted =
                """
                package com.example.demo;
                public class SampleService {
                    /** Updated doc with extra commentary */
                    // inline comment
                    public String greet(String name) {
                        return "hi "   +   name;
                    }
                }
                """;

        var r1 = extractor.extractFile("sample", "sample/SampleService.java", base);
        var r2 = extractor.extractFile("sample", "sample/SampleService.java", reformatted);

        String fp1 =
                r1.artifacts().stream()
                        .filter(a -> "greet".equals(a.name()))
                        .findFirst()
                        .orElseThrow()
                        .fingerprint();
        String fp2 =
                r2.artifacts().stream()
                        .filter(a -> "greet".equals(a.name()))
                        .findFirst()
                        .orElseThrow()
                        .fingerprint();

        assertThat(fp1).isEqualTo(fp2);
    }

    @Test
    void shouldRecordRecoverableDiagnosticsForBrokenJavaSource() {
        String broken =
                """
                package com.example.broken;
                public class Broken {
                    public void missingBrace() {
                """;

        var result = extractor.extractFile("broken", "broken/Broken.java", broken);

        assertThat(result.diagnostics()).isNotEmpty();
    }

    @Test
    void shouldAssignDistinctEndpointIdsForSameMethodAndPathWithDifferentMappingConditions() {
        String source =
                """
                package com.example.demo;

                import org.springframework.http.MediaType;
                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.PostMapping;
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                @RequestMapping("/api/items")
                public class ItemController {
                    @GetMapping
                    public String listPlain() { return "plain"; }

                    @GetMapping(params = "detailed=true")
                    public String listDetailed() { return "detailed"; }

                    @GetMapping(headers = "X-Api-Version=2")
                    public String listV2Header() { return "v2"; }

                    @GetMapping(produces = MediaType.APPLICATION_XML_VALUE)
                    public String listXml() { return "<items/>"; }

                    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = "application/json")
                    public String createJson() { return "json"; }

                    @PostMapping(consumes = "application/xml", produces = "application/xml")
                    public String createXml() { return "xml"; }
                }
                """;

        var result =
                extractor.extractFile(
                        "item-service",
                        "item-service/src/main/java/com/example/demo/ItemController.java",
                        source);

        var endpoints =
                result.artifacts().stream().filter(a -> a.kind() == ArtifactKind.ENDPOINT).toList();

        assertThat(endpoints).hasSize(6);
        assertThat(endpoints.stream().map(CodeArtifact::id).distinct()).hasSize(6);
        assertThat(endpoints.getFirst().id()).isEqualTo("api:endpoint:item-service:GET:/api/items");
    }
}
