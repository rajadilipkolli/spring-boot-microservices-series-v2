/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import java.util.List;

public record RepairDecision(
        String candidateId,
        String sectionId,
        String filePath,
        DecisionOutcome outcome,
        double finalConfidence,
        boolean structuralValid,
        double changedLineRatio,
        List<ComplexityReason> complexityReasons,
        String explanation,
        String patchedSection,
        String patchedFileContent,
        String todoCommentBlock) {

    public enum DecisionOutcome {
        NO_ACTION,
        AUTO_FIX,
        HUMAN_REVIEW
    }

    public enum ComplexityReason {
        MERMAID_EDIT,
        MULTIPLE_SECTIONS,
        REMOVAL_WITHOUT_REPLACEMENT,
        SEMANTIC_OR_UNITS_MISMATCH,
        VERIFIER_OR_VALIDATOR_ERROR,
        CHANGED_LINE_RATIO_EXCEEDED,
        PATCH_FAILED,
        STRUCTURAL_FAILURE,
        VALIDATION_REJECTED,
        UNSUPPORTED_CLAIMS,
        LOW_CONFIDENCE
    }
}
