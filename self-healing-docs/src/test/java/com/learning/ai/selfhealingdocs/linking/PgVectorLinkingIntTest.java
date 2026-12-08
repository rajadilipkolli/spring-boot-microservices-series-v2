/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.linking;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.common.AbstractIntegrationTest;
import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import com.learning.ai.selfhealingdocs.model.DocumentLink;
import com.learning.ai.selfhealingdocs.model.DocumentLink.LinkMatchType;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import com.learning.ai.selfhealingdocs.model.LineSpan;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * Live pgvector + Ollama {@code nomic-embed-text} semantic linking integration test using
 * Testcontainers (skipped automatically when Docker is unavailable).
 */
@TestPropertySource(
        properties = {
            "self-healing.min-link-similarity=0.50",
            "spring.ai.ollama.init.chat.include=false"
        })
class PgVectorLinkingIntTest extends AbstractIntegrationTest {

    @Autowired private SemanticLinker semanticLinker;

    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanVectorStore() {
        jdbcTemplate.execute("TRUNCATE TABLE self_healing_docs_vectors");
    }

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
