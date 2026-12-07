/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

public record ExtractionDiagnostic(
        DiagnosticSeverity severity,
        String extractor,
        String filePath,
        int lineNumber,
        String message) {

    public enum DiagnosticSeverity {
        INFO,
        WARNING,
        ERROR
    }
}
