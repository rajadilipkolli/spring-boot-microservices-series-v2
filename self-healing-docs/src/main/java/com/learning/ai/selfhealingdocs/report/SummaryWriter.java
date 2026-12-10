/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.report;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher.PublishResult;
import com.learning.ai.selfhealingdocs.model.ArtifactChange;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import com.learning.ai.selfhealingdocs.model.MappingDocument;
import com.learning.ai.selfhealingdocs.model.RepairDecision;
import com.learning.ai.selfhealingdocs.model.RepairDecision.DecisionOutcome;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate.CandidateRankingResult;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate.SkippedCandidate;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Generates {@code report.md}, appends the GitHub Actions step summary, and writes the five
 * delimited Action outputs to {@code GITHUB_OUTPUT}.
 */
@Service
public class SummaryWriter {

    private final SelfHealingProperties properties;
    private final UnaryOperator<String> envLookup;

    @Autowired
    public SummaryWriter(SelfHealingProperties properties) {
        this(properties, System::getenv);
    }

    public SummaryWriter(SelfHealingProperties properties, UnaryOperator<String> envLookup) {
        this.properties = properties;
        this.envLookup = envLookup;
    }

    public Path write(
            Path repoRoot,
            MappingDocument mapping,
            List<ArtifactChange> changes,
            CandidateRankingResult ranking,
            List<VerificationResult> verifications,
            List<RepairDecision> decisions,
            PublishResult publishResult)
            throws IOException {
        Path outputDir = repoRoot.toAbsolutePath().normalize().resolve(properties.getOutputDir());
        Files.createDirectories(outputDir);
        Path reportPath = outputDir.resolve("report.md");

        long staleCount = verifications.stream().filter(VerificationResult::stale).count();
        long autoFixCount =
                decisions.stream().filter(d -> d.outcome() == DecisionOutcome.AUTO_FIX).count();
        long reviewCount =
                decisions.stream().filter(d -> d.outcome() == DecisionOutcome.HUMAN_REVIEW).count();

        String reportMarkdown =
                buildMarkdownReport(
                        mapping,
                        changes,
                        ranking,
                        verifications,
                        decisions,
                        publishResult,
                        staleCount,
                        autoFixCount,
                        reviewCount);
        Files.writeString(reportPath, reportMarkdown, StandardCharsets.UTF_8);

        String stepSummaryPath = envLookup.apply("GITHUB_STEP_SUMMARY");
        if (stepSummaryPath != null && !stepSummaryPath.isBlank()) {
            Files.writeString(
                    Path.of(stepSummaryPath),
                    reportMarkdown + "\n",
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        }

        String githubOutputPath = envLookup.apply("GITHUB_OUTPUT");
        if (githubOutputPath != null && !githubOutputPath.isBlank()) {
            StringBuilder out = new StringBuilder();
            appendOutput(out, "stale-count", String.valueOf(staleCount));
            appendOutput(out, "autofix-count", String.valueOf(autoFixCount));
            appendOutput(out, "review-count", String.valueOf(reviewCount));
            appendOutput(
                    out,
                    "correction-pr-url",
                    publishResult != null && publishResult.correctionPrUrl() != null
                            ? publishResult.correctionPrUrl()
                            : "");
            appendOutput(out, "report-path", reportPath.toString());
            Files.writeString(
                    Path.of(githubOutputPath),
                    out.toString(),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        }

        return reportPath;
    }

    public String buildMarkdownReport(
            MappingDocument mapping,
            List<ArtifactChange> changes,
            CandidateRankingResult ranking,
            List<VerificationResult> verifications,
            List<RepairDecision> decisions,
            PublishResult publishResult,
            long staleCount,
            long autoFixCount,
            long reviewCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("## Self-Healing Docs Analysis Report\n\n");
        sb.append("| Metric | Value |\n");
        sb.append("| :--- | :--- |\n");
        sb.append("| Artifacts Extracted | ").append(mapping.artifacts().size()).append(" |\n");
        sb.append("| Config Properties | ")
                .append(mapping.configProperties().size())
                .append(" |\n");
        sb.append("| Markdown Sections | ").append(mapping.sections().size()).append(" |\n");
        sb.append("| Code-to-Doc Links | ").append(mapping.links().size()).append(" |\n");
        sb.append("| Detected Changes | ").append(changes.size()).append(" |\n");
        sb.append("| Candidates Evaluated | ").append(ranking.selected().size()).append(" |\n");
        sb.append("| Stale Sections | ").append(staleCount).append(" |\n");
        sb.append("| Auto-Fix Decisions | ").append(autoFixCount).append(" |\n");
        sb.append("| Human-Review Decisions | ").append(reviewCount).append(" |\n\n");

        if (publishResult != null
                && publishResult.correctionPrUrl() != null
                && !publishResult.correctionPrUrl().isBlank()) {
            sb.append("**Correction PR:** ").append(publishResult.correctionPrUrl()).append("\n\n");
        }
        if (publishResult != null && publishResult.forkSummaryOnly()) {
            sb.append(
                    "> Fork PR detected: step summary only (no branch/PR/comment mutations).\n\n");
        } else if (publishResult != null
                && publishResult.skippedByGuard()
                && publishResult.guardReason() != null
                && !publishResult.guardReason().isBlank()) {
            sb.append("> Publishing skipped: ").append(publishResult.guardReason()).append("\n\n");
        }

        List<RepairDecision> reviews =
                decisions.stream()
                        .filter(d -> d.outcome() == DecisionOutcome.HUMAN_REVIEW)
                        .toList();
        if (!reviews.isEmpty()) {
            sb.append("### Human Review Queue\n\n");
            for (RepairDecision r : reviews) {
                sb.append("- `")
                        .append(r.sectionId())
                        .append("` (")
                        .append(String.format(Locale.ROOT, "confidence=%.2f", r.finalConfidence()))
                        .append(", reasons=")
                        .append(r.complexityReasons())
                        .append("): ")
                        .append(r.explanation())
                        .append('\n');
            }
            sb.append('\n');
        }

        if (!ranking.skipped().isEmpty()) {
            sb.append("### Skipped Candidates (max-sections)\n\n");
            for (SkippedCandidate skipped : ranking.skipped()) {
                sb.append("- `")
                        .append(skipped.sectionId())
                        .append("` / `")
                        .append(skipped.artifactId())
                        .append("` (")
                        .append(skipped.changeType())
                        .append(", score=")
                        .append(String.format(Locale.ROOT, "%.1f", skipped.rankScore()))
                        .append("): ")
                        .append(skipped.reason())
                        .append('\n');
            }
            sb.append('\n');
        }

        if (!mapping.diagnostics().isEmpty()) {
            sb.append("### Extraction Diagnostics\n\n");
            for (ExtractionDiagnostic diag : mapping.diagnostics()) {
                sb.append("- [")
                        .append(diag.severity())
                        .append("] ")
                        .append(diag.extractor())
                        .append(" `")
                        .append(diag.filePath())
                        .append(":")
                        .append(diag.lineNumber())
                        .append("`: ")
                        .append(diag.message())
                        .append('\n');
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static void appendOutput(StringBuilder sb, String key, String value) {
        String delimiter = "EOF_" + UUID.randomUUID().toString().replace("-", "");
        sb.append(key)
                .append("<<")
                .append(delimiter)
                .append('\n')
                .append(value == null ? "" : value)
                .append('\n')
                .append(delimiter)
                .append('\n');
    }
}
