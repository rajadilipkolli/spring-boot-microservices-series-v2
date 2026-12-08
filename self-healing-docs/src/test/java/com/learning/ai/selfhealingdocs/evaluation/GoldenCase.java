/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.evaluation;

import java.util.List;
import java.util.Map;

public record GoldenCase(
        String id,
        Category category,
        String description,
        Map<String, String> baseFiles,
        Map<String, String> headFiles,
        String targetDocPath,
        String expectedSectionHeading,
        boolean expectedStale,
        boolean expectedAutoFix,
        boolean expectedPipelineDetected,
        List<String> expectedKeywords,
        int humanRubricAccuracy,
        int humanRubricMinimalism,
        int humanRubricReadability) {

    public enum Category {
        REAL_DRIFT,
        SEEDED_POSITIVE,
        NEGATIVE,
        EXPECTED_FALSE_NEGATIVE
    }
}
