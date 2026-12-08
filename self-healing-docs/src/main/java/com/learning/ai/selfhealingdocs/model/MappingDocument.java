/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import java.util.List;

public record MappingDocument(
        String schemaVersion,
        String generatedAt,
        String baseSha,
        String headSha,
        List<CodeArtifact> artifacts,
        List<ConfigPropertyEntry> configProperties,
        List<MarkdownSection> sections,
        List<DocumentLink> links,
        List<ExtractionDiagnostic> diagnostics) {

    public static final String CURRENT_SCHEMA_VERSION = "1.0.0";
}
