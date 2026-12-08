/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.diff;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.extract.JavaCodeExtractor;
import com.learning.ai.selfhealingdocs.linking.ExactLinker;
import com.learning.ai.selfhealingdocs.markdown.MarkdownParser;
import com.learning.ai.selfhealingdocs.model.ArtifactChange;
import com.learning.ai.selfhealingdocs.model.ArtifactChange.ChangeType;
import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry;
import com.learning.ai.selfhealingdocs.model.DeterministicMismatch.MismatchType;
import com.learning.ai.selfhealingdocs.model.DocumentLink;
import com.learning.ai.selfhealingdocs.model.DocumentLink.LinkMatchType;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;
import com.learning.ai.selfhealingdocs.model.GitEventContext;
import com.learning.ai.selfhealingdocs.model.LineSpan;
import com.learning.ai.selfhealingdocs.model.MappingDocument;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CandidateBuilderTest {

    private final MarkdownParser markdownParser = new MarkdownParser();

    @Test
    void shouldCollectHardEvidenceUseHeadDocsRankAndCapAtMaxSections() {
        SelfHealingProperties props = new SelfHealingProperties();
        props.setMaxSections(1);
        CandidateBuilder builder = new CandidateBuilder(props, markdownParser);

        String baseMd =
                """
                # Service

                ## Endpoints

                Call `/catalog-service/api/catalog`.

                ## Config

                Default `catalog.page-size` is `20`.
                """;
        List<MarkdownSection> baseSections =
                markdownParser.parse("catalog-service/README.md", baseMd);
        MarkdownSection endpointsSec = baseSections.get(1);
        MarkdownSection configSec = baseSections.get(2);

        CodeArtifact baseEndpoint =
                new CodeArtifact(
                        "api:endpoint:catalog-service:GET:/api/catalog",
                        ArtifactKind.ENDPOINT,
                        "catalog-service",
                        "CatalogController.java",
                        "getAll",
                        "getAll()",
                        "",
                        List.of("GET"),
                        List.of("/api/catalog"),
                        List.of(),
                        List.of(),
                        false,
                        "fp1",
                        new LineSpan(10, 14),
                        Map.of());
        CodeArtifact headEndpoint =
                new CodeArtifact(
                        "api:endpoint:catalog-service:GET:/api/v2/catalog",
                        ArtifactKind.ENDPOINT,
                        "catalog-service",
                        "CatalogController.java",
                        "getAll",
                        "getAll()",
                        "",
                        List.of("GET"),
                        List.of("/api/v2/catalog"),
                        List.of(),
                        List.of(),
                        false,
                        "fp2",
                        new LineSpan(10, 14),
                        Map.of());

        ConfigPropertyEntry baseCfg =
                new ConfigPropertyEntry(
                        "config:key:catalog-service:catalog.pagesize",
                        "catalog-service",
                        "catalog.pagesize",
                        "catalog.page-size",
                        "int",
                        "20",
                        List.of(),
                        List.of(),
                        new LineSpan(2, 2));
        ConfigPropertyEntry headCfg =
                new ConfigPropertyEntry(
                        "config:key:catalog-service:catalog.pagesize",
                        "catalog-service",
                        "catalog.pagesize",
                        "catalog.page-size",
                        "int",
                        "50",
                        List.of(),
                        List.of(),
                        new LineSpan(2, 2));

        MappingDocument mapping =
                new MappingDocument(
                        "1.0.0",
                        "now",
                        "base",
                        "head",
                        List.of(baseEndpoint),
                        List.of(baseCfg),
                        baseSections,
                        List.of(
                                new DocumentLink(
                                        baseEndpoint.id(),
                                        endpointsSec.id(),
                                        LinkMatchType.EXACT,
                                        1.0,
                                        false,
                                        List.of("endpoint")),
                                new DocumentLink(
                                        baseCfg.id(),
                                        configSec.id(),
                                        LinkMatchType.EXACT,
                                        1.0,
                                        false,
                                        List.of("config"))),
                        List.of());

        ArtifactChange endpointChange =
                new ArtifactChange(
                        headEndpoint.id(),
                        baseEndpoint.id(),
                        ChangeType.API,
                        ChangeKind.MODIFIED,
                        "catalog-service",
                        "CatalogController.java",
                        "CatalogController.java",
                        "@GetMapping(\"/api/catalog\")",
                        "@GetMapping(\"/api/v2/catalog\")",
                        true,
                        baseEndpoint,
                        headEndpoint,
                        null,
                        null);
        ArtifactChange configChange =
                new ArtifactChange(
                        headCfg.id(),
                        null,
                        ChangeType.CONFIGURATION,
                        ChangeKind.MODIFIED,
                        "catalog-service",
                        "application.yml",
                        "application.yml",
                        "page-size: 20",
                        "page-size: 50",
                        false,
                        null,
                        null,
                        baseCfg,
                        headCfg);

        GitDiffSnapshot snapshot =
                new GitDiffSnapshot(
                        new GitEventContext(
                                "base", "head", 1, false, false, "dev", "feat", "main", "o/r",
                                "o/r"),
                        List.of(),
                        Map.of(),
                        Map.of());

        var result =
                builder.buildCandidates(mapping, snapshot, List.of(configChange, endpointChange));

        assertThat(result.selected()).hasSize(1);
        assertThat(result.skipped()).hasSize(1);
        var top = result.selected().getFirst();
        assertThat(top.sectionId()).isEqualTo(endpointsSec.id());
        assertThat(top.hardEvidence()).anyMatch(m -> m.type() == MismatchType.ENDPOINT_DRIFT);
        assertThat(top.numberedDocLines()).contains("   5: Call `/catalog-service/api/catalog`.");
    }

    @Test
    void shouldRetainOnlyTheStrongestLinkAndItsInferenceFlag() {
        List<MarkdownSection> sections =
                markdownParser.parse("README.md", "# Direct win\n\n## Rename win\n");
        String directWins = sections.get(0).id();
        String renameWins = sections.get(1).id();
        MappingDocument mapping =
                new MappingDocument(
                        "1.0.0",
                        "now",
                        "base",
                        "head",
                        List.of(),
                        List.of(),
                        sections,
                        List.of(
                                new DocumentLink(
                                        "current",
                                        directWins,
                                        LinkMatchType.EXACT,
                                        1.0,
                                        false,
                                        List.of("current reference")),
                                new DocumentLink(
                                        "old",
                                        directWins,
                                        LinkMatchType.EXACT,
                                        1.0,
                                        false,
                                        List.of("old reference")),
                                new DocumentLink(
                                        "current",
                                        renameWins,
                                        LinkMatchType.SEMANTIC,
                                        0.6,
                                        true,
                                        List.of("semantic reference")),
                                new DocumentLink(
                                        "old",
                                        renameWins,
                                        LinkMatchType.EXACT,
                                        1.0,
                                        false,
                                        List.of("old reference"))),
                        List.of());
        ArtifactChange change =
                new ArtifactChange(
                        "current",
                        "old",
                        ChangeType.FEATURE,
                        ChangeKind.RENAMED,
                        "root",
                        "Old.java",
                        "Current.java",
                        "",
                        "",
                        false,
                        null,
                        null,
                        null,
                        null);
        GitDiffSnapshot snapshot = new GitDiffSnapshot(null, List.of(), Map.of(), Map.of());

        var result =
                new CandidateBuilder(new SelfHealingProperties(), markdownParser)
                        .buildCandidates(mapping, snapshot, List.of(change));

        assertThat(result.selected())
                .satisfiesExactly(
                        direct -> {
                            assertThat(direct.candidateId()).isEqualTo("current->" + directWins);
                            assertThat(direct.linkEvidence()).containsExactly("current reference");
                            assertThat(direct.inferredLink()).isFalse();
                        },
                        renamed -> {
                            assertThat(renamed.candidateId()).isEqualTo("current->" + renameWins);
                            assertThat(renamed.linkEvidence()).containsExactly("old reference");
                            assertThat(renamed.inferredLink()).isTrue();
                        });
        assertThat(result.skipped()).isEmpty();
    }

    @Test
    void shouldScopeDefaultDriftToKeyAssociatedLineAndIgnoreUnrelatedOccurrences() {
        SelfHealingProperties props = new SelfHealingProperties();
        CandidateBuilder builder = new CandidateBuilder(props, markdownParser);

        String mdWithoutValueForKey =
                """
                # Service

                ## Config

                Configure `catalog.page-size` for pagination.
                Supports up to 20 concurrent requests in gateway.
                """;
        MarkdownSection sectionNoVal =
                markdownParser.parse("catalog-service/README.md", mdWithoutValueForKey).get(1);

        String mdWithKeyValueAndUnrelatedNewVal =
                """
                # Service

                ## Config

                | Property | Default |
                | :--- | :--- |
                | `catalog.page-size` | `20` |
                Max batch limit is 50 items.
                """;
        MarkdownSection sectionWithVal =
                markdownParser
                        .parse("catalog-service/README.md", mdWithKeyValueAndUnrelatedNewVal)
                        .get(1);

        ConfigPropertyEntry baseCfg =
                new ConfigPropertyEntry(
                        "config:key:catalog-service:catalog.pagesize",
                        "catalog-service",
                        "catalog.pagesize",
                        "catalog.page-size",
                        "int",
                        "20",
                        List.of(),
                        List.of(),
                        new LineSpan(2, 2));
        ConfigPropertyEntry headCfg =
                new ConfigPropertyEntry(
                        "config:key:catalog-service:catalog.pagesize",
                        "catalog-service",
                        "catalog.pagesize",
                        "catalog.page-size",
                        "int",
                        "50",
                        List.of(),
                        List.of(),
                        new LineSpan(2, 2));
        ArtifactChange configChange =
                new ArtifactChange(
                        headCfg.id(),
                        null,
                        ChangeType.CONFIGURATION,
                        ChangeKind.MODIFIED,
                        "catalog-service",
                        "application.yml",
                        "application.yml",
                        "page-size: 20",
                        "page-size: 50",
                        false,
                        null,
                        null,
                        baseCfg,
                        headCfg);

        assertThat(builder.collectDeterministicMismatches(configChange, sectionNoVal)).isEmpty();

        String examples =
                """
                ## Config

                Set `catalog.page-size=20` for this example.

                | Property | Default | Example |
                | --- | --- | --- |
                | `catalog.page-size` | 50 | 20 |
                | catalog.page-size | 20% | 50 |
                | catalog.other | 20 | catalog.page-size |

                ```text
                Default `catalog.page-size` is 20.
                ```
                """;
        MarkdownSection exampleSection =
                markdownParser.parse("catalog-service/README.md", examples).getFirst();
        assertThat(builder.collectDeterministicMismatches(configChange, exampleSection)).isEmpty();

        var mismatches = builder.collectDeterministicMismatches(configChange, sectionWithVal);
        assertThat(mismatches)
                .hasSize(1)
                .first()
                .satisfies(m -> {
                    assertThat(m.type()).isEqualTo(MismatchType.DEFAULT_DRIFT);
                    assertThat(m.docLine()).isEqualTo(7);
                });
    }

    @Test
    void shouldLinkQualifiedMethodsAndOnlyReportRemovalsForTheNamedOwner() {
        JavaCodeExtractor extractor = new JavaCodeExtractor();
        List<CodeArtifact> artifacts = new ArrayList<>();
        for (String owner : List.of("OrderService", "PaymentService", "OrderController")) {
            artifacts.addAll(
                    extractor
                            .extractFile(
                                    "svc",
                                    "svc/" + owner + ".java",
                                    """
                                    package example;
                                    public class %s {
                                        %s
                                        public int find() { return 1; }
                                    }
                                    """
                                            .formatted(
                                                    owner,
                                                    owner.endsWith("Controller")
                                                            ? "@GetMapping(\"/orders\")"
                                                            : ""))
                            .artifacts());
        }
        MarkdownSection section =
                markdownParser
                        .parse(
                                "svc/README.md",
                                "# Usage\n\nCall `OrderService#find` or `OrderController#find`.")
                        .getFirst();
        CodeArtifact paymentFind =
                artifacts.stream()
                        .filter(a ->
                                a.kind() == ArtifactKind.METHOD
                                        && a.filePath().contains("PaymentService"))
                        .findFirst()
                        .orElseThrow();
        assertThat(new ExactLinker().link(artifacts, List.of(), List.of(section)))
                .extracting(DocumentLink::artifactId)
                .containsExactlyInAnyOrderElementsOf(
                        artifacts.stream()
                                .filter(a -> !a.filePath().contains("PaymentService"))
                                .map(CodeArtifact::id)
                                .toList());

        CandidateBuilder builder =
                new CandidateBuilder(new SelfHealingProperties(), markdownParser);
        for (CodeArtifact method :
                artifacts.stream().filter(a -> "find".equals(a.name())).toList()) {
            ArtifactChange removal =
                    new ArtifactChange(
                            method.id(),
                            null,
                            ChangeType.FEATURE,
                            ChangeKind.REMOVED,
                            method.module(),
                            method.filePath(),
                            null,
                            "",
                            "",
                            false,
                            method,
                            null,
                            null,
                            null);
            assertThat(builder.collectDeterministicMismatches(removal, section))
                    .hasSize(method.equals(paymentFind) ? 0 : 1);
        }
    }
}
