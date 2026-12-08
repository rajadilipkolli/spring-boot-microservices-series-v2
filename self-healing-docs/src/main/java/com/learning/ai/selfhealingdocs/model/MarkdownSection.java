/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import java.util.List;

public record MarkdownSection(
        String id,
        String filePath,
        int level,
        String headingText,
        String headingPath,
        String slug,
        LineSpan ownSpan,
        LineSpan descendantSpan,
        String rawContent,
        List<MarkdownReference> references) {

    public enum ReferenceType {
        ENDPOINT_PATH,
        CONFIG_KEY,
        CODE_SYMBOL,
        FILE_PATH,
        CLI_COMMAND,
        DEPENDENCY_VERSION,
        MERMAID_BLOCK
    }

    public record MarkdownReference(
            ReferenceType type, String target, int lineNumber, String rawSnippet) {}
}
