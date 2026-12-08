/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.patch;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.model.CorrectionProposal;
import com.learning.ai.selfhealingdocs.model.CorrectionProposal.TextEdit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Applies minimal {@link CorrectionProposal} edits using exact-once matching strictly inside a
 * target section span, preserving surrounding whitespace, line endings, and computing changed-line
 * ratios.
 */
@Component
public class SectionPatcher {

    public record PatchResult(
            boolean applied,
            boolean exceedsChangedLineRatio,
            double changedLineRatio,
            String originalSection,
            String patchedSection,
            String patchedFileContent,
            String failureReason) {}

    private final SelfHealingProperties properties;

    public SectionPatcher(SelfHealingProperties properties) {
        this.properties = properties;
    }

    public PatchResult applyPatch(
            String fullFileContent,
            int sectionStartLine,
            int sectionEndLine,
            CorrectionProposal proposal) {
        if (fullFileContent == null || fullFileContent.isEmpty()) {
            return failed("", "", "File content is empty");
        }
        if (proposal == null || proposal.edits() == null || proposal.edits().isEmpty()) {
            return failed("", "", "No edits supplied");
        }

        String lineEnding = detectLineEnding(fullFileContent);
        String normalizedFile = fullFileContent.replace("\r\n", "\n");
        boolean trailingNewline = normalizedFile.endsWith("\n");
        String[] fileLines = normalizedFile.split("\n", -1);

        if (sectionStartLine < 1
                || sectionEndLine < sectionStartLine
                || sectionEndLine > fileLines.length) {
            return failed(
                    "",
                    "",
                    "Section span ["
                            + sectionStartLine
                            + ", "
                            + sectionEndLine
                            + "] out of bounds for "
                            + fileLines.length
                            + " lines");
        }

        List<String> originalSectionLines =
                Arrays.asList(fileLines).subList(sectionStartLine - 1, sectionEndLine);
        String originalSection = String.join("\n", originalSectionLines);
        String workingSection = originalSection;

        for (TextEdit edit : proposal.edits()) {
            String originalText = edit.originalText().replace("\r\n", "\n");
            String replacementText = edit.replacementText().replace("\r\n", "\n");

            int firstIdx = workingSection.indexOf(originalText);
            if (firstIdx < 0) {
                return failed(
                        restoreLineEndings(originalSection, lineEnding),
                        "",
                        "Exact match not found inside section span for: " + originalText);
            }
            int secondIdx = workingSection.indexOf(originalText, firstIdx + 1);
            if (secondIdx >= 0) {
                return failed(
                        restoreLineEndings(originalSection, lineEnding),
                        "",
                        "Ambiguous multiple matches inside section span for: " + originalText);
            }
            workingSection =
                    workingSection.substring(0, firstIdx)
                            + replacementText
                            + workingSection.substring(firstIdx + originalText.length());
        }

        double ratio = computeChangedLineRatio(originalSection, workingSection);
        boolean exceedsRatio = ratio > properties.getChangedLineRatioThreshold();

        List<String> rebuiltLines = new ArrayList<>();
        for (int i = 0; i < sectionStartLine - 1; i++) {
            rebuiltLines.add(fileLines[i]);
        }
        rebuiltLines.addAll(Arrays.asList(workingSection.split("\n", -1)));
        for (int i = sectionEndLine; i < fileLines.length; i++) {
            rebuiltLines.add(fileLines[i]);
        }

        String rebuiltNormalized = String.join("\n", rebuiltLines);
        if (trailingNewline && !rebuiltNormalized.endsWith("\n")) {
            rebuiltNormalized = rebuiltNormalized + "\n";
        }

        return new PatchResult(
                true,
                exceedsRatio,
                ratio,
                restoreLineEndings(originalSection, lineEnding),
                restoreLineEndings(workingSection, lineEnding),
                restoreLineEndings(rebuiltNormalized, lineEnding),
                null);
    }

    static double computeChangedLineRatio(String originalSection, String patchedSection) {
        String[] oldLines = originalSection.split("\n", -1);
        String[] newLines = patchedSection.split("\n", -1);
        int total = Math.max(1, oldLines.length);
        int maxLen = Math.max(oldLines.length, newLines.length);
        int changed = 0;
        for (int i = 0; i < maxLen; i++) {
            String a = i < oldLines.length ? oldLines[i] : null;
            String b = i < newLines.length ? newLines[i] : null;
            if (a == null || !a.equals(b)) {
                changed++;
            }
        }
        return (double) changed / total;
    }

    private static String detectLineEnding(String content) {
        return content.contains("\r\n") ? "\r\n" : "\n";
    }

    private static String restoreLineEndings(String normalized, String lineEnding) {
        if ("\r\n".equals(lineEnding)) {
            return normalized.replace("\n", "\r\n");
        }
        return normalized;
    }

    private static PatchResult failed(
            String originalSection, String patchedSection, String reason) {
        return new PatchResult(false, false, 1.0, originalSection, patchedSection, "", reason);
    }
}
