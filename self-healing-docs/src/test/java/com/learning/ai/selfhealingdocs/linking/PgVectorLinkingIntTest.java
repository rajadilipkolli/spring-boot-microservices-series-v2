/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.linking;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import com.learning.ai.selfhealingdocs.model.DocumentLink;
import com.learning.ai.selfhealingdocs.model.DocumentLink.LinkMatchType;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import com.learning.ai.selfhealingdocs.model.LineSpan;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.BindMode;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.ollama.OllamaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Live pgvector + Ollama {@code nomic-embed-text} semantic linking integration test, gated on
 * {@code OLLAMA_API_KEY} (or {@code RUN_LIVE_AI_TESTS}).
 */
@Testcontainers
@EnabledIfEnvironmentVariable(named = "OLLAMA_API_KEY", matches = ".+")
@SpringBootTest(
        properties = {
            "self-healing.semantic-linking-enabled=true",
            "self-healing.min-link-similarity=0.50",
            "spring.ai.ollama.init.pull-model-strategy=WHEN_MISSING",
            "spring.ai.ollama.embedding.options.model=nomic-embed-text",
            "spring.ai.vectorstore.pgvector.initialize-schema=true"
        })
class PgVectorLinkingIntTest {

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17"))
                    .withDatabaseName("self_healing_docs")
                    .withStartupTimeout(Duration.ofMinutes(2));

    @Container @ServiceConnection
    static final OllamaContainer OLLAMA =
            new OllamaContainer(DockerImageName.parse("ollama/ollama"))
                    .withFileSystemBind(
                            System.getProperty("user.home") + "/.ollama",
                            "/root/.ollama",
                            BindMode.READ_WRITE);

    @Autowired private SemanticLinker semanticLinker;

    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    void shouldLinkUnlinkedItemsViaNomicEmbedTextAndDeduplicatePersistedContentHashes() {
        CodeArtifact artifact =
                new CodeArtifact(
                        StableIdFactory.typeId(
                                "catalog-service", "com.example.CatalogSearchService"),
                        ArtifactKind.TYPE,
                        "catalog-service",
                        "catalog-service/CatalogSearchService.java",
                        "CatalogSearchService",
                        "com.example.CatalogSearchService",
                        "Performs full-text product catalog filtering by price range and SKU",
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        false,
                        "fp-search",
                        new LineSpan(1, 30),
                        Map.of("fqcn", "com.example.CatalogSearchService"));

        MarkdownSection section =
                new MarkdownSection(
                        "doc:section:catalog-service/README.md#search",
                        "catalog-service/README.md",
                        2,
                        "Product Filtering",
                        "Catalog > Product Filtering",
                        "product-filtering",
                        new LineSpan(10, 14),
                        new LineSpan(10, 14),
                        "Filter products in the catalog by price range or SKU.",
                        List.of());

        List<ExtractionDiagnostic> diagnostics = new ArrayList<>();
        List<DocumentLink> firstLinks =
                semanticLinker.linkUnlinked(
                        List.of(artifact), List.of(), List.of(section), List.of(), diagnostics);

        assertThat(firstLinks)
                .anyMatch(l ->
                        l.matchType() == LinkMatchType.SEMANTIC
                                && l.artifactId().equals(artifact.id()));

        Integer countAfterFirst =
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM self_healing_docs_vectors", Integer.class);
        assertThat(countAfterFirst).isEqualTo(1);

        semanticLinker.linkUnlinked(
                List.of(artifact), List.of(), List.of(section), List.of(), diagnostics);

        Integer countAfterSecond =
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM self_healing_docs_vectors", Integer.class);
        assertThat(countAfterSecond).isEqualTo(1);
    }
}
