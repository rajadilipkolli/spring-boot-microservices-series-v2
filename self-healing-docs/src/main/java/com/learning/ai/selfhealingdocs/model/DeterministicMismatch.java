/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

public record DeterministicMismatch(
        MismatchType type,
        String artifactId,
        String sectionId,
        int docLine,
        String description,
        String expectedValue,
        String actualValue) {

    public enum MismatchType {
        ENDPOINT_DRIFT,
        DEFAULT_DRIFT,
        REMOVED_SYMBOL
    }
}
