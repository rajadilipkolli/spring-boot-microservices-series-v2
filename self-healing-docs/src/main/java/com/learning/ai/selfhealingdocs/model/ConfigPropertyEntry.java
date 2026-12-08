/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import java.util.List;

public record ConfigPropertyEntry(
        String id,
        String module,
        String canonicalKey,
        String rawKey,
        String type,
        String resolvedDefault,
        List<ConfigValueSource> sources,
        List<String> consumers,
        LineSpan span) {

    public enum SourceKind {
        CODE_INITIALIZER,
        VALUE_ANNOTATION,
        APPLICATION_PROPERTIES,
        APPLICATION_YAML,
        ENV_PLACEHOLDER
    }

    public record ConfigValueSource(
            SourceKind kind, String filePath, String rawValue, int precedence, LineSpan span) {}
}
