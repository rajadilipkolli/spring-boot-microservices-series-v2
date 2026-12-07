/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.cli.PipelineService;
import com.learning.ai.selfhealingdocs.cli.PipelineService.AnalysisRunResult;
import com.learning.ai.selfhealingdocs.common.AbstractIntegrationTest;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties.ScanMode;
import com.learning.ai.selfhealingdocs.evaluation.AccuracyMetricsCalculator.CaseOutcome;
import com.learning.ai.selfhealingdocs.evaluation.AccuracyMetricsCalculator.MetricsSummary;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import com.learning.ai.selfhealingdocs.model.RepairDecision;
import com.learning.ai.selfhealingdocs.model.RepairDecision.DecisionOutcome;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Full-pipeline accuracy evaluation harness modeled after {@code RAGASEvaluationIntTest}.
 * Materializes JGit commits for all {@code golden-cases.json} entries, runs the pipeline with
 * mocked GitHub publishing, and writes {@code target/accuracy-report.md}.
 */
class AccuracyEvaluationIntTest extends AbstractIntegrationTest {

    @Autowired private PipelineService pipelineService;

    @Autowired private SelfHealingProperties properties;

    @MockitoBean private GitHubPublisher gitHubPublisher;

    @Test
    void evaluateGoldenCases(@TempDir Path tempDir) throws Exception {
        List<GoldenCase> cases = new GoldenCaseLoader().load("golden-cases.json");
        assertThat(cases).isNotEmpty();

        List<CaseOutcome> outcomes = new ArrayList<>();
        for (GoldenCase gc : cases) {
            Path repoDir = tempDir.resolve(gc.id());
            Files.createDirectories(repoDir);
            String baseSha;
            String headSha;
            try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
                for (Map.Entry<String, String> e : gc.baseFiles().entrySet()) {
                    Path p = repoDir.resolve(e.getKey());
                    Files.createDirectories(p.getParent());
                    Files.writeString(p, e.getValue());
                }
                git.add().addFilepattern(".").call();
                RevCommit baseCommit = git.commit().setMessage("base").call();
                baseSha = baseCommit.getName();

                for (String oldPath : gc.baseFiles().keySet()) {
                    if (!gc.headFiles().containsKey(oldPath)) {
                        Files.deleteIfExists(repoDir.resolve(oldPath));
                        git.rm().addFilepattern(oldPath).call();
                    }
                }
                for (Map.Entry<String, String> e : gc.headFiles().entrySet()) {
                    Path p = repoDir.resolve(e.getKey());
                    Files.createDirectories(p.getParent());
                    Files.writeString(p, e.getValue());
                }
                git.add().addFilepattern(".").call();
                RevCommit headCommit = git.commit().setMessage("head").call();
                headSha = headCommit.getName();
            }

            properties.setRepoRoot(repoDir.toString());
            properties.setOutputDir("target/eval/" + gc.id());
            properties.setMode(ScanMode.PR);
            properties.setBaseSha(baseSha);
            properties.setHeadSha(headSha);

            AnalysisRunResult result = pipelineService.runFullPipeline(false);
            Map<String, MarkdownSection> sectionsById =
                    result.mapping().sections().stream()
                            .collect(Collectors.toMap(MarkdownSection::id, s -> s, (a, b) -> a));
            List<VerificationResult> matchingVerifications =
                    AccuracyMetricsCalculator.filterMatchingVerifications(
                            result.verifications(), sectionsById, gc);
            Set<String> matchingSectionIds =
                    sectionsById.values().stream()
                            .filter(s -> AccuracyMetricsCalculator.matchesTargetSection(s, gc))
                            .map(MarkdownSection::id)
                            .collect(Collectors.toSet());
            List<RepairDecision> matchingDecisions =
                    result.decisions().stream()
                            .filter(d -> matchingSectionIds.contains(d.sectionId()))
                            .toList();

            boolean predictedStale =
                    matchingVerifications.stream().anyMatch(VerificationResult::stale);
            boolean predictedAutoFix =
                    matchingDecisions.stream()
                            .anyMatch(d -> d.outcome() == DecisionOutcome.AUTO_FIX);
            boolean structuralValid =
                    matchingDecisions.stream().allMatch(RepairDecision::structuralValid);
            double maxConf =
                    matchingVerifications.stream()
                            .mapToDouble(VerificationResult::adjustedConfidence)
                            .max()
                            .orElse(0.0);

            outcomes.add(
                    new CaseOutcome(
                            gc,
                            predictedStale,
                            predictedAutoFix,
                            structuralValid,
                            maxConf,
                            "live-eval"));
        }

        assertThat(outcomes).hasSameSizeAs(cases);
        MetricsSummary summary = AccuracyMetricsCalculator.compute(outcomes);
        Path reportPath = Path.of("target/accuracy-report.md");
        AccuracyMetricsCalculator.writeReport(reportPath, summary, outcomes);
        assertThat(reportPath).exists();
        assertThat(summary.f1()).isGreaterThanOrEqualTo(0.75);
    }
}
