/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.linking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import com.learning.ai.selfhealingdocs.model.DocumentLink;
import com.learning.ai.selfhealingdocs.model.DocumentLink.LinkMatchType;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import com.learning.ai.selfhealingdocs.model.LineSpan;
import com.learning.ai.selfhealingdocs.model.MappingDocument;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import com.learning.ai.selfhealingdocs.model.MarkdownSection.MarkdownReference;
import com.learning.ai.selfhealingdocs.model.MarkdownSection.ReferenceType;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.autoconfigure.PgVectorStoreProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

class StableIdFactoryAndLinkingTest {

    @Test
    void shouldKeepStableIdsDistinctForOverloadsAndIndependentOfLines() {
        String id1 =
                StableIdFactory.methodId(
                        "catalog-service",
                        "com.example.CatalogController",
                        "find",
                        List.of("String"));
        String id2 =
                StableIdFactory.methodId(
                        "catalog-service",
                        "com.example.CatalogController",
                        "find",
                        List.of("Long"));
        assertThat(id1).isNotEqualTo(id2);
        assertThat(StableIdFactory.canonicalizeConfigKey("application.inventory-service-url"))
                .isEqualTo(
                        StableIdFactory.canonicalizeConfigKey("application.inventoryServiceUrl"));
    }

    @Test
    void shouldUseExactLinkingFirstAndDeduplicateSemanticEmbeddingsByContentHash(
            @TempDir Path tempDir) throws IOException {
        CodeArtifact linkedEndpoint =
                new CodeArtifact(
                        StableIdFactory.endpointId("catalog-service", "GET", "/api/catalog"),
                        ArtifactKind.ENDPOINT,
                        "catalog-service",
                        "catalog-service/CatalogController.java",
                        "getAll",
                        "getAll()",
                        "",
                        List.of("GET"),
                        List.of("/api/catalog"),
                        List.of(),
                        List.of(),
                        false,
                        "fp1",
                        new LineSpan(10, 15),
                        Map.of());
        CodeArtifact unlinkedService =
                new CodeArtifact(
                        StableIdFactory.typeId("catalog-service", "com.example.PricingService"),
                        ArtifactKind.TYPE,
                        "catalog-service",
                        "catalog-service/PricingService.java",
                        "PricingService",
                        "com.example.PricingService",
                        "Handles pricing",
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        false,
                        "fp2",
                        new LineSpan(1, 20),
                        Map.of("fqcn", "com.example.PricingService"));

        MarkdownSection exactSection =
                new MarkdownSection(
                        "doc:section:catalog-service/README.md#endpoints",
                        "catalog-service/README.md",
                        2,
                        "Endpoints",
                        "Catalog > Endpoints",
                        "endpoints",
                        new LineSpan(10, 15),
                        new LineSpan(10, 15),
                        "`/catalog-service/api/catalog`",
                        List.of(
                                new MarkdownReference(
                                        ReferenceType.ENDPOINT_PATH,
                                        "/catalog-service/api/catalog",
                                        12,
                                        "/catalog-service/api/catalog")));
        MarkdownSection unlinkedSection =
                new MarkdownSection(
                        "doc:section:catalog-service/README.md#pricing",
                        "catalog-service/README.md",
                        2,
                        "Pricing",
                        "Catalog > Pricing",
                        "pricing",
                        new LineSpan(20, 25),
                        new LineSpan(20, 25),
                        "Dynamic product pricing rules",
                        List.of());

        SelfHealingProperties props = new SelfHealingProperties();
        props.setSemanticLinkingEnabled(true);
        props.setMinLinkSimilarity(0.75);

        VectorStore vectorStore = mock(VectorStore.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<VectorStore> vsProvider = mock(ObjectProvider.class);
        when(vsProvider.getIfAvailable()).thenReturn(vectorStore);
        @SuppressWarnings("unchecked")
        ObjectProvider<JdbcTemplate> jdbcProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PgVectorStoreProperties> pgPropsProvider = mock(ObjectProvider.class);

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(
                        List.of(
                                Document.builder()
                                        .id("hash-1")
                                        .text("PricingService")
                                        .metadata(
                                                Map.of(
                                                        "artifactId",
                                                        unlinkedService.id(),
                                                        "module",
                                                        "catalog-service"))
                                        .score(0.88)
                                        .build()));

        SemanticLinker semanticLinker =
                new SemanticLinker(props, vsProvider, jdbcProvider, pgPropsProvider);
        LinkingEngine engine = new LinkingEngine(new ExactLinker(), semanticLinker);
        List<ExtractionDiagnostic> diagnostics = new ArrayList<>();

        List<DocumentLink> firstRun =
                engine.link(
                        List.of(linkedEndpoint, unlinkedService),
                        List.of(),
                        List.of(exactSection, unlinkedSection),
                        diagnostics);
        assertThat(firstRun)
                .anyMatch(l ->
                        l.matchType() == LinkMatchType.EXACT
                                && l.artifactId().equals(linkedEndpoint.id()));
        assertThat(firstRun)
                .anyMatch(l ->
                        l.matchType() == LinkMatchType.SEMANTIC
                                && l.artifactId().equals(unlinkedService.id())
                                && l.confidence() == 0.88);

        // Second run with persisted session hash must not re-embed the same unlinked artifact
        engine.link(
                List.of(linkedEndpoint, unlinkedService),
                List.of(),
                List.of(exactSection, unlinkedSection),
                diagnostics);
        verify(vectorStore, times(1)).add(anyList());

        MappingStore store = new MappingStore(JsonMapper.builder().build());
        Path jsonPath = tempDir.resolve("mapping.json");
        MappingDocument doc =
                new MappingDocument(
                        MappingDocument.CURRENT_SCHEMA_VERSION,
                        "2026-12-07T18:00:00Z",
                        "base",
                        "head",
                        List.of(linkedEndpoint, unlinkedService),
                        List.of(),
                        List.of(exactSection, unlinkedSection),
                        firstRun,
                        diagnostics);
        store.save(jsonPath, doc);
        MappingDocument loaded = store.load(jsonPath);
        assertThat(loaded).isEqualTo(doc);
    }
}
