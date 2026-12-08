/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.linking;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry;
import com.learning.ai.selfhealingdocs.model.DocumentLink;
import com.learning.ai.selfhealingdocs.model.DocumentLink.LinkMatchType;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic.DiagnosticSeverity;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.autoconfigure.PgVectorStoreProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Links remaining unlinked artifacts and Markdown sections via Ollama {@code nomic-embed-text}
 * embeddings and Spring AI pgvector, using SHA-256 content-hash IDs to avoid re-embedding persisted
 * documents.
 */
@Component
public class SemanticLinker {

    private static final Logger LOGGER = LoggerFactory.getLogger(SemanticLinker.class);
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("[A-Za-z0-9_]+");

    private final SelfHealingProperties properties;
    private final Optional<VectorStore> vectorStore;
    private final Optional<JdbcTemplate> jdbcTemplate;
    private final Optional<PgVectorStoreProperties> pgVectorProperties;
    private final Set<String> sessionPersistedIds = new HashSet<>();

    public SemanticLinker(
            SelfHealingProperties properties,
            ObjectProvider<VectorStore> vectorStoreProvider,
            ObjectProvider<JdbcTemplate> jdbcTemplateProvider,
            ObjectProvider<PgVectorStoreProperties> pgVectorPropsProvider) {
        this.properties = properties;
        this.vectorStore = Optional.ofNullable(vectorStoreProvider.getIfAvailable());
        this.jdbcTemplate = Optional.ofNullable(jdbcTemplateProvider.getIfAvailable());
        this.pgVectorProperties = Optional.ofNullable(pgVectorPropsProvider.getIfAvailable());
    }

    public List<DocumentLink> linkUnlinked(
            List<CodeArtifact> artifacts,
            List<ConfigPropertyEntry> configProperties,
            List<MarkdownSection> sections,
            List<DocumentLink> exactLinks,
            List<ExtractionDiagnostic> diagnostics) {
        if (!properties.isSemanticLinkingEnabled() || vectorStore.isEmpty()) {
            return List.of();
        }

        Set<String> linkedArtifacts = new HashSet<>();
        Set<String> linkedSections = new HashSet<>();
        for (DocumentLink link : exactLinks) {
            linkedArtifacts.add(link.artifactId());
            linkedSections.add(link.sectionId());
        }

        List<CodeArtifact> unlinkedArtifacts =
                artifacts.stream().filter(a -> !linkedArtifacts.contains(a.id())).toList();
        List<ConfigPropertyEntry> unlinkedConfigs =
                configProperties.stream().filter(c -> !linkedArtifacts.contains(c.id())).toList();
        List<MarkdownSection> unlinkedSections =
                sections.stream().filter(s -> !linkedSections.contains(s.id())).toList();

        if ((unlinkedArtifacts.isEmpty() && unlinkedConfigs.isEmpty())
                || unlinkedSections.isEmpty()) {
            return List.of();
        }

        try {
            List<Document> candidateDocs = new ArrayList<>();
            for (CodeArtifact artifact : unlinkedArtifacts) {
                candidateDocs.add(toDocument(artifact));
            }
            for (ConfigPropertyEntry config : unlinkedConfigs) {
                candidateDocs.add(toDocument(config));
            }

            List<Document> missingDocs = filterExistingDocuments(candidateDocs);
            if (!missingDocs.isEmpty()) {
                vectorStore.get().add(missingDocs);
                for (Document doc : missingDocs) {
                    sessionPersistedIds.add(doc.getId());
                }
            }

            List<DocumentLink> semanticLinks = new ArrayList<>();
            double threshold = properties.getMinLinkSimilarity();
            for (MarkdownSection section : unlinkedSections) {
                String queryText = summarizeSection(section);
                if (queryText.isBlank()) {
                    continue;
                }
                List<Document> matches =
                        vectorStore
                                .get()
                                .similaritySearch(
                                        SearchRequest.builder()
                                                .query(queryText)
                                                .topK(3)
                                                .similarityThreshold(threshold)
                                                .build());
                if (matches == null) {
                    continue;
                }
                for (Document match : matches) {
                    Object artifactIdObj = match.getMetadata().get("artifactId");
                    Object moduleObj = match.getMetadata().get("module");
                    if (artifactIdObj == null) {
                        continue;
                    }
                    String artifactModule = moduleObj == null ? "root" : moduleObj.toString();
                    String docModule = ExactLinker.inferDocModule(section.filePath());
                    if (!ExactLinker.moduleMatches(artifactModule, docModule)) {
                        continue;
                    }
                    double score = match.getScore() != null ? match.getScore() : threshold;
                    if (score < threshold) {
                        continue;
                    }
                    semanticLinks.add(
                            new DocumentLink(
                                    artifactIdObj.toString(),
                                    section.id(),
                                    LinkMatchType.SEMANTIC,
                                    score,
                                    true,
                                    List.of(
                                            String.format(
                                                    "Semantic similarity %.3f via %s (%s)",
                                                    score,
                                                    properties.getEmbeddingModel(),
                                                    match.getId()))));
                }
            }
            return semanticLinks;
        } catch (RuntimeException e) {
            LOGGER.warn("Semantic linking skipped due to runtime error: {}", e.getMessage());
            diagnostics.add(
                    new ExtractionDiagnostic(
                            DiagnosticSeverity.WARNING,
                            "SemanticLinker",
                            "pgvector",
                            1,
                            "Semantic linking skipped: " + e.getMessage()));
            return List.of();
        }
    }

    private List<Document> filterExistingDocuments(List<Document> candidates) {
        List<Document> unpersisted =
                candidates.stream().filter(d -> !sessionPersistedIds.contains(d.getId())).toList();
        if (unpersisted.isEmpty() || jdbcTemplate.isEmpty() || pgVectorProperties.isEmpty()) {
            return unpersisted;
        }

        try {
            String schema = pgVectorProperties.get().getSchemaName();
            String table = pgVectorProperties.get().getTableName();
            if (!SAFE_IDENTIFIER.matcher(schema).matches()
                    || !SAFE_IDENTIFIER.matcher(table).matches()) {
                return unpersisted;
            }
            String placeholders = String.join(",", Collections.nCopies(unpersisted.size(), "?"));
            String sql =
                    "SELECT id::text FROM "
                            + schema
                            + "."
                            + table
                            + " WHERE id::text IN ("
                            + placeholders
                            + ")";
            Object[] params = unpersisted.stream().map(Document::getId).toArray();
            List<String> existingList = jdbcTemplate.get().queryForList(sql, String.class, params);
            Set<String> existingIds = new HashSet<>(existingList);
            sessionPersistedIds.addAll(existingIds);
            return unpersisted.stream().filter(d -> !existingIds.contains(d.getId())).toList();
        } catch (RuntimeException e) {
            LOGGER.debug("Unable to query existing pgvector embeddings by ID: {}", e.getMessage());
            return unpersisted;
        }
    }

    private static Document toDocument(CodeArtifact artifact) {
        String text =
                String.join(
                        " ",
                        artifact.kind().name(),
                        artifact.module(),
                        artifact.name(),
                        artifact.signature(),
                        String.join(" ", artifact.endpointPaths()),
                        artifact.javadoc());
        String contentHashId = StableIdFactory.contentHash(artifact.id() + ":" + text);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("artifactId", artifact.id());
        metadata.put("module", artifact.module());
        metadata.put("kind", artifact.kind().name());
        metadata.put("contentHash", contentHashId);
        return Document.builder().id(contentHashId).text(text).metadata(metadata).build();
    }

    private static Document toDocument(ConfigPropertyEntry config) {
        String text =
                String.join(
                        " ",
                        "CONFIG_PROPERTY",
                        config.module(),
                        config.rawKey(),
                        config.canonicalKey(),
                        config.type(),
                        config.resolvedDefault() == null ? "" : config.resolvedDefault());
        String contentHashId = StableIdFactory.contentHash(config.id() + ":" + text);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("artifactId", config.id());
        metadata.put("module", config.module());
        metadata.put("kind", "CONFIG_PROPERTY");
        metadata.put("contentHash", contentHashId);
        return Document.builder().id(contentHashId).text(text).metadata(metadata).build();
    }

    private static String summarizeSection(MarkdownSection section) {
        String content = section.rawContent() == null ? "" : section.rawContent();
        String trimmed = content.length() > 1500 ? content.substring(0, 1500) : content;
        return section.headingPath() + "\n" + trimmed;
    }
}
