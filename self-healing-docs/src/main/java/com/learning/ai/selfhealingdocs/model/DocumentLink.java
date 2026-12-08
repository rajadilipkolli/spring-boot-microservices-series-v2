/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import java.util.List;

public record DocumentLink(
        String artifactId,
        String sectionId,
        LinkMatchType matchType,
        double confidence,
        boolean inferred,
        List<String> evidence) {

    public enum LinkMatchType {
        EXACT,
        SEMANTIC
    }
}
