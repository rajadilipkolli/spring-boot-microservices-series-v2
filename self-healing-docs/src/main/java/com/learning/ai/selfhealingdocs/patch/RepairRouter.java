/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.patch;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.model.CorrectionProposal;
import com.learning.ai.selfhealingdocs.model.CorrectionProposal.TextEdit;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;
import com.learning.ai.selfhealingdocs.model.RepairDecision;
import com.learning.ai.selfhealingdocs.model.RepairDecision.ComplexityReason;
import com.learning.ai.selfhealingdocs.model.RepairDecision.DecisionOutcome;
import com.learning.ai.selfhealingdocs.model.ValidationResult;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import com.learning.ai.selfhealingdocs.patch.CorrectionGenerator.GenerationOutcome;
import com.learning.ai.selfhealingdocs.patch.CorrectionValidator.ValidationOutcome;
import com.learning.ai.selfhealingdocs.patch.SectionPatcher.PatchResult;
import com.learning.ai.selfhealingdocs.patch.StructuralValidator.StructuralCheckResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Coordinates repair generation, span-contained patching, structural + LLM validation, and
 * confidence/complexity routing between automatic fixes and human-review {@code TODO} drafts.
 */
@Service
public class RepairRouter {

    private final SelfHealingProperties properties;
    private final CorrectionGenerator generator;
    private final SectionPatcher sectionPatcher;
    private final StructuralValidator structuralValidator;
    private final CorrectionValidator correctionValidator;

    public RepairRouter(
            SelfHealingProperties properties,
            CorrectionGenerator generator,
            SectionPatcher sectionPatcher,
            StructuralValidator structuralValidator,
            CorrectionValidator correctionValidator) {
        this.properties = properties;
        this.generator = generator;
        this.sectionPatcher = sectionPatcher;
        this.structuralValidator = structuralValidator;
        this.correctionValidator = correctionValidator;
    }

    public List<RepairDecision> routeAll(
            List<VerificationCandidate> candidates,
            List<VerificationResult> verifications,
            Map<String, String> fileContentsByPath) {
        Map<String, VerificationResult> verificationByCandidate =
                verifications.stream()
                        .collect(
                                Collectors.toMap(
                                        VerificationResult::candidateId, v -> v, (a, b) -> a));

        Map<String, Long> staleSectionCountByArtifact =
                candidates.stream()
                        .filter(c -> {
                            VerificationResult v = verificationByCandidate.get(c.candidateId());
                            return v != null && v.stale();
                        })
                        .collect(
                                Collectors.groupingBy(
                                        c -> c.change().artifactId(),
                                        Collectors.mapping(
                                                VerificationCandidate::sectionId,
                                                Collectors.collectingAndThen(
                                                        Collectors.toSet(),
                                                        s -> (long) s.size()))));

        Map<String, String> workingFiles = new LinkedHashMap<>(fileContentsByPath);
        List<VerificationCandidate> bottomUpCandidates =
                candidates.stream()
                        .sorted(
                                Comparator.comparing(VerificationCandidate::sectionFilePath)
                                        .thenComparing(
                                                Comparator.comparingInt(
                                                                VerificationCandidate
                                                                        ::sectionStartLine)
                                                        .reversed()))
                        .toList();

        List<RepairDecision> decisions = new ArrayList<>();
        for (VerificationCandidate candidate : bottomUpCandidates) {
            VerificationResult verification = verificationByCandidate.get(candidate.candidateId());
            if (verification == null) {
                continue;
            }
            String fileContent = workingFiles.getOrDefault(candidate.sectionFilePath(), "");
            boolean multiSection =
                    staleSectionCountByArtifact.getOrDefault(candidate.change().artifactId(), 0L)
                            > 1;
            RepairDecision decision =
                    routeSingle(candidate, verification, fileContent, multiSection);
            if (decision.outcome() == DecisionOutcome.AUTO_FIX) {
                workingFiles.put(candidate.sectionFilePath(), decision.patchedFileContent());
            }
            decisions.add(decision);
        }
        return decisions;
    }

    public RepairDecision routeSingle(
            VerificationCandidate candidate,
            VerificationResult verification,
            String fullFileContent,
            boolean affectsMultipleSections) {
        if (!verification.stale() && !verification.error() && !verification.routeToHumanReview()) {
            return new RepairDecision(
                    candidate.candidateId(),
                    candidate.sectionId(),
                    candidate.sectionFilePath(),
                    DecisionOutcome.NO_ACTION,
                    verification.adjustedConfidence(),
                    true,
                    0.0,
                    List.of(),
                    verification.explanation(),
                    "",
                    fullFileContent,
                    "");
        }

        Set<ComplexityReason> reasons = new LinkedHashSet<>();
        if (verification.error() || verification.routeToHumanReview()) {
            reasons.add(ComplexityReason.VERIFIER_OR_VALIDATOR_ERROR);
        }
        if (affectsMultipleSections) {
            reasons.add(ComplexityReason.MULTIPLE_SECTIONS);
        }

        GenerationOutcome generation = generator.generate(candidate, verification);
        if (generation.error() || generation.proposal() == null) {
            reasons.add(ComplexityReason.VERIFIER_OR_VALIDATOR_ERROR);
            String msg =
                    generation.errorMessage() != null
                            ? generation.errorMessage()
                            : verification.explanation();
            return humanReviewDecision(
                    candidate,
                    verification,
                    0.0,
                    false,
                    0.0,
                    reasons,
                    msg,
                    "",
                    fullFileContent,
                    null);
        }

        CorrectionProposal proposal = generation.proposal();
        PatchResult patchResult =
                sectionPatcher.applyPatch(
                        fullFileContent,
                        candidate.sectionStartLine(),
                        candidate.sectionEndLine(),
                        proposal);

        if (!patchResult.applied()) {
            reasons.add(ComplexityReason.PATCH_FAILED);
            return humanReviewDecision(
                    candidate,
                    verification,
                    0.0,
                    false,
                    patchResult.changedLineRatio(),
                    reasons,
                    patchResult.failureReason(),
                    "",
                    fullFileContent,
                    proposal);
        }

        if (patchResult.exceedsChangedLineRatio()) {
            reasons.add(ComplexityReason.CHANGED_LINE_RATIO_EXCEEDED);
        }

        StructuralCheckResult structural =
                structuralValidator.validate(
                        fullFileContent,
                        patchResult.patchedFileContent(),
                        candidate.sectionStartLine(),
                        candidate.sectionEndLine(),
                        patchResult.patchedSection());
        if (!structural.valid()) {
            reasons.add(ComplexityReason.STRUCTURAL_FAILURE);
        }

        ValidationOutcome validationOutcome =
                correctionValidator.validate(
                        candidate.change().newCode(),
                        patchResult.originalSection(),
                        patchResult.patchedSection());
        if (validationOutcome.error() || validationOutcome.result() == null) {
            reasons.add(ComplexityReason.VERIFIER_OR_VALIDATOR_ERROR);
        }

        ValidationResult valResult = validationOutcome.result();
        double finalConfidence;
        if (!structural.valid()) {
            finalConfidence = 0.0;
        } else if (valResult != null) {
            finalConfidence = Math.min(verification.adjustedConfidence(), valResult.confidence());
        } else {
            finalConfidence = 0.0;
        }

        if (valResult != null) {
            if (!Boolean.TRUE.equals(valResult.approved())) {
                reasons.add(ComplexityReason.VALIDATION_REJECTED);
            }
            if (Boolean.TRUE.equals(valResult.introducesUnsupportedClaims())) {
                reasons.add(ComplexityReason.UNSUPPORTED_CLAIMS);
            }
        }

        if (touchesMermaid(patchResult.originalSection(), proposal)) {
            reasons.add(ComplexityReason.MERMAID_EDIT);
        }
        if (isRemovalWithoutReplacement(candidate, proposal)) {
            reasons.add(ComplexityReason.REMOVAL_WITHOUT_REPLACEMENT);
        }
        if (isSemanticOrUnitsMismatch(candidate, verification, proposal, valResult)) {
            reasons.add(ComplexityReason.SEMANTIC_OR_UNITS_MISMATCH);
        }
        if (finalConfidence < properties.getConfidenceThreshold()) {
            reasons.add(ComplexityReason.LOW_CONFIDENCE);
        }

        boolean canAutoFix =
                structural.valid()
                        && !patchResult.exceedsChangedLineRatio()
                        && valResult != null
                        && Boolean.TRUE.equals(valResult.approved())
                        && !Boolean.TRUE.equals(valResult.introducesUnsupportedClaims())
                        && reasons.isEmpty()
                        && finalConfidence >= properties.getConfidenceThreshold();

        if (canAutoFix) {
            return new RepairDecision(
                    candidate.candidateId(),
                    candidate.sectionId(),
                    candidate.sectionFilePath(),
                    DecisionOutcome.AUTO_FIX,
                    finalConfidence,
                    true,
                    patchResult.changedLineRatio(),
                    List.of(),
                    proposal.summary(),
                    patchResult.patchedSection(),
                    patchResult.patchedFileContent(),
                    "");
        }

        String explanation = buildReviewExplanation(verification, proposal, valResult, structural);
        return humanReviewDecision(
                candidate,
                verification,
                finalConfidence,
                structural.valid(),
                patchResult.changedLineRatio(),
                reasons,
                explanation,
                patchResult.patchedSection(),
                patchResult.patchedFileContent(),
                proposal);
    }

    private static boolean touchesMermaid(String originalSection, CorrectionProposal proposal) {
        if (originalSection.contains("```mermaid")) {
            for (TextEdit edit : proposal.edits()) {
                if (edit.originalText().contains("mermaid")
                        || edit.originalText().contains("-->")
                        || edit.originalText().contains("flowchart")
                        || edit.originalText().contains("graph ")
                        || edit.replacementText().contains("-->")
                        || isInsideMermaidBlock(originalSection, edit.originalText())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isInsideMermaidBlock(String section, String needle) {
        int idx = section.indexOf(needle);
        if (idx < 0) {
            return false;
        }
        boolean inMermaid = false;
        int pos = 0;
        for (String line : section.split("\n", -1)) {
            String trimmed = line.stripLeading();
            if (!inMermaid && trimmed.startsWith("```mermaid")) {
                inMermaid = true;
            } else if (inMermaid && trimmed.startsWith("```")) {
                inMermaid = false;
            }
            if (inMermaid && idx >= pos && idx <= pos + line.length()) {
                return true;
            }
            pos += line.length() + 1;
        }
        return false;
    }

    private static boolean isRemovalWithoutReplacement(
            VerificationCandidate candidate, CorrectionProposal proposal) {
        if (proposal.removalWithoutReplacement()) {
            return true;
        }
        for (TextEdit edit : proposal.edits()) {
            if (edit.replacementText().isBlank()) {
                return true;
            }
        }
        return candidate.change().changeKind() == ChangeKind.REMOVED
                && proposal.edits().stream().anyMatch(e -> e.replacementText().isBlank());
    }

    private static boolean isSemanticOrUnitsMismatch(
            VerificationCandidate candidate,
            VerificationResult verification,
            CorrectionProposal proposal,
            ValidationResult valResult) {
        if (proposal.semanticOrUnitsMismatch()) {
            return true;
        }
        StringBuilder corpus = new StringBuilder();
        corpus.append(verification.explanation()).append(' ');
        if (valResult != null && valResult.issues() != null) {
            corpus.append(String.join(" ", valResult.issues())).append(' ');
        }
        String lower = corpus.toString().toLowerCase(Locale.ROOT);
        return lower.contains("units mismatch")
                || lower.contains("unit mismatch")
                || lower.contains("milliseconds")
                || lower.contains("seconds vs");
    }

    private static String buildReviewExplanation(
            VerificationResult verification,
            CorrectionProposal proposal,
            ValidationResult valResult,
            StructuralCheckResult structural) {
        List<String> parts = new ArrayList<>();
        if (verification.explanation() != null && !verification.explanation().isBlank()) {
            parts.add(verification.explanation());
        }
        if (proposal != null && proposal.summary() != null && !proposal.summary().isBlank()) {
            parts.add("Proposal: " + proposal.summary());
        }
        if (valResult != null && valResult.issues() != null && !valResult.issues().isEmpty()) {
            parts.add("Validator issues: " + String.join("; ", valResult.issues()));
        }
        if (structural != null && !structural.valid()) {
            parts.add("Structural failures: " + String.join("; ", structural.violations()));
        }
        return String.join(" | ", parts);
    }

    private static RepairDecision humanReviewDecision(
            VerificationCandidate candidate,
            VerificationResult verification,
            double confidence,
            boolean structuralValid,
            double ratio,
            Set<ComplexityReason> reasons,
            String explanation,
            String patchedSection,
            String patchedFileContent,
            CorrectionProposal proposal) {
        String todoBlock = formatTodoMarker(explanation, confidence, reasons, proposal);
        return new RepairDecision(
                candidate.candidateId(),
                candidate.sectionId(),
                candidate.sectionFilePath(),
                DecisionOutcome.HUMAN_REVIEW,
                confidence,
                structuralValid,
                ratio,
                List.copyOf(reasons),
                explanation,
                patchedSection,
                patchedFileContent,
                todoBlock);
    }

    static String formatTodoMarker(
            String explanation,
            double confidence,
            Set<ComplexityReason> reasons,
            CorrectionProposal proposal) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!-- TODO(self-healing-docs): ")
                .append(explanation)
                .append(
                        String.format(
                                Locale.ROOT, " (confidence=%.2f, reasons=%s)", confidence, reasons))
                .append('\n');
        if (proposal != null && proposal.edits() != null) {
            for (TextEdit edit : proposal.edits()) {
                sb.append("Proposed edit (").append(edit.reason()).append("):\n");
                sb.append("- ").append(edit.originalText().replace('\n', ' ')).append('\n');
                sb.append("+ ").append(edit.replacementText().replace('\n', ' ')).append('\n');
            }
        }
        sb.append("-->");
        return sb.toString();
    }
}
