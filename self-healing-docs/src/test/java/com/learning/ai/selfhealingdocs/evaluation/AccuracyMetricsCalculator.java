/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.evaluation;

import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Computes section-level and auto-fix quality metrics and writes {@code target/accuracy-report.md}.
 */
public final class AccuracyMetricsCalculator {

    private AccuracyMetricsCalculator() {}

    public record CaseOutcome(
            GoldenCase goldenCase,
            boolean predictedStale,
            boolean predictedAutoFix,
            boolean structuralValid,
            double confidence,
            String notes) {}

    public record MetricsSummary(
            int totalCases,
            int tp,
            int fp,
            int fn,
            int tn,
            double precision,
            double recall,
            double f1,
            double accuracy,
            double autoFixPrecision,
            double autoFixStructuralPassRate) {}

    public static MetricsSummary compute(List<CaseOutcome> outcomes) {
        int tp = 0;
        int fp = 0;
        int fn = 0;
        int tn = 0;
        int autoFixAttempted = 0;
        int autoFixCorrect = 0;
        int autoFixStructurallyValid = 0;

        for (CaseOutcome o : outcomes) {
            boolean expected = o.goldenCase().expectedStale();
            boolean predicted = o.predictedStale();
            if (expected && predicted) {
                tp++;
            } else if (!expected && predicted) {
                fp++;
            } else if (expected) {
                fn++;
            } else {
                tn++;
            }

            if (o.predictedAutoFix()) {
                autoFixAttempted++;
                if (o.goldenCase().expectedAutoFix()) {
                    autoFixCorrect++;
                }
                if (o.structuralValid()) {
                    autoFixStructurallyValid++;
                }
            }
        }

        double precision = tp + fp == 0 ? 1.0 : (double) tp / (tp + fp);
        double recall = tp + fn == 0 ? 1.0 : (double) tp / (tp + fn);
        double f1 =
                (precision + recall) == 0 ? 0.0 : (2 * precision * recall) / (precision + recall);
        double accuracy = outcomes.isEmpty() ? 0.0 : (double) (tp + tn) / outcomes.size();
        double autoFixPrecision =
                autoFixAttempted == 0 ? 1.0 : (double) autoFixCorrect / autoFixAttempted;
        double structuralRate =
                autoFixAttempted == 0 ? 1.0 : (double) autoFixStructurallyValid / autoFixAttempted;

        return new MetricsSummary(
                outcomes.size(),
                tp,
                fp,
                fn,
                tn,
                precision,
                recall,
                f1,
                accuracy,
                autoFixPrecision,
                structuralRate);
    }

    public static void writeReport(
            Path reportPath, MetricsSummary summary, List<CaseOutcome> outcomes)
            throws IOException {
        Path parent = reportPath.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("# Self-Healing Docs Accuracy Evaluation Report\n\n");
        sb.append("## Aggregate Metrics\n\n");
        sb.append("| Metric | Value |\n");
        sb.append("| :--- | :--- |\n");
        sb.append("| Total Cases | ").append(summary.totalCases()).append(" |\n");
        sb.append("| TP / FP / FN / TN | ")
                .append(summary.tp())
                .append(" / ")
                .append(summary.fp())
                .append(" / ")
                .append(summary.fn())
                .append(" / ")
                .append(summary.tn())
                .append(" |\n");
        sb.append(
                String.format(Locale.ROOT, "| Section Precision | %.3f |\n", summary.precision()));
        sb.append(String.format(Locale.ROOT, "| Section Recall | %.3f |\n", summary.recall()));
        sb.append(String.format(Locale.ROOT, "| Section F1 | %.3f |\n", summary.f1()));
        sb.append(String.format(Locale.ROOT, "| Section Accuracy | %.3f |\n", summary.accuracy()));
        sb.append(
                String.format(
                        Locale.ROOT,
                        "| Auto-Fix Precision | %.3f |\n",
                        summary.autoFixPrecision()));
        sb.append(
                String.format(
                        Locale.ROOT,
                        "| Auto-Fix Structural Pass Rate | %.3f |\n\n",
                        summary.autoFixStructuralPassRate()));

        sb.append("## Per-Case Results & Human Rubric (1-5)\n\n");
        sb.append(
                "| Case ID | Category | Expected Stale | Predicted Stale | Expected Auto-Fix | Predicted Auto-Fix | Structural Valid | Confidence | Rubric (Acc/Min/Read) | Notes |\n");
        sb.append("| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |\n");
        for (CaseOutcome o : outcomes) {
            GoldenCase gc = o.goldenCase();
            sb.append(
                    String.format(
                            Locale.ROOT,
                            "| `%s` | %s | %s | %s | %s | %s | %s | %.2f | %d / %d / %d | %s |\n",
                            gc.id(),
                            gc.category(),
                            gc.expectedStale(),
                            o.predictedStale(),
                            gc.expectedAutoFix(),
                            o.predictedAutoFix(),
                            o.structuralValid(),
                            o.confidence(),
                            gc.humanRubricAccuracy(),
                            gc.humanRubricMinimalism(),
                            gc.humanRubricReadability(),
                            o.notes()));
        }
        Files.writeString(reportPath, sb.toString(), StandardCharsets.UTF_8);
    }

    public static List<VerificationResult> filterMatchingVerifications(
            List<VerificationResult> verifications,
            Map<String, MarkdownSection> sectionsById,
            GoldenCase gc) {
        return verifications.stream()
                .filter(v -> matchesTargetSection(sectionsById.get(v.sectionId()), gc))
                .toList();
    }

    public static boolean matchesTargetSection(MarkdownSection section, GoldenCase gc) {
        if (section == null || gc.targetDocPath() == null || gc.expectedSectionHeading() == null) {
            return false;
        }
        String sectionPath = section.filePath().replace('\\', '/');
        String expectedPath = gc.targetDocPath().replace('\\', '/');
        if (!sectionPath.equals(expectedPath)) {
            return false;
        }
        return gc.expectedSectionHeading().equals(section.headingText())
                || gc.expectedSectionHeading().equals(section.headingPath());
    }
}
