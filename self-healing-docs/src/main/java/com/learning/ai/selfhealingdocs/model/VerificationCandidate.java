/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import com.learning.ai.selfhealingdocs.model.ArtifactChange.ChangeType;
import java.util.List;

public record VerificationCandidate(
        String candidateId,
        String sectionId,
        String sectionFilePath,
        String headingPath,
        int sectionStartLine,
        int sectionEndLine,
        String numberedDocLines,
        ArtifactChange change,
        double linkConfidence,
        boolean inferredLink,
        List<String> linkEvidence,
        List<DeterministicMismatch> hardEvidence,
        double rankScore) {

    public record SkippedCandidate(
            String sectionId,
            String artifactId,
            ChangeType changeType,
            double rankScore,
            String reason) {}

    public record CandidateRankingResult(
            List<VerificationCandidate> selected, List<SkippedCandidate> skipped) {}
}
