/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.cli.PipelineService;
import com.learning.ai.selfhealingdocs.cli.PipelineService.AnalysisRunResult;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties.ScanMode;
import com.learning.ai.selfhealingdocs.evaluation.AccuracyMetricsCalculator.CaseOutcome;
import com.learning.ai.selfhealingdocs.evaluation.AccuracyMetricsCalculator.MetricsSummary;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher;
import com.learning.ai.selfhealingdocs.model.RepairDecision;
import com.learning.ai.selfhealingdocs.model.RepairDecision.DecisionOutcome;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.BindMode;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.ollama.OllamaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Key-gated full-pipeline accuracy evaluation harness modeled after {@code RAGASEvaluationIntTest}.
 * Materializes JGit commits for all {@code golden-cases.json} entries, runs the pipeline with
 * mocked GitHub publishing, and writes {@code target/accuracy-report.md}.
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "OLLAMA_API_KEY", matches = ".+")
@SpringBootTest(
        properties = {
            "self-healing.semantic-linking-enabled=true",
            "spring.ai.ollama.init.pull-model-strategy=WHEN_MISSING",
            "spring.ai.ollama.embedding.options.model=nomic-embed-text",
            "spring.ai.vectorstore.pgvector.initialize-schema=true"
        })
class AccuracyEvaluationIntTest {

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17"))
                    .withDatabaseName("self_healing_docs")
                    .withStartupTimeout(Duration.ofMinutes(2));

    @Container @ServiceConnection
    static final OllamaContainer OLLAMA =
            new OllamaContainer(DockerImageName.parse("ollama/ollama"))
                    .withFileSystemBind(
                            System.getProperty("user.home") + "/.ollama",
                            "/root/.ollama",
                            BindMode.READ_WRITE);

    @Autowired private PipelineService pipelineService;

    @Autowired private SelfHealingProperties properties;

    @MockitoBean private GitHubPublisher gitHubPublisher;

    private final List<CaseOutcome> outcomes = new ArrayList<>();

    @Test
    void evaluateGoldenCases(@TempDir Path tempDir) throws Exception {
        List<GoldenCase> cases = new GoldenCaseLoader().load("golden-cases.json");
        assertThat(cases).isNotEmpty();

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
            boolean predictedStale =
                    result.verifications().stream().anyMatch(VerificationResult::stale);
            boolean predictedAutoFix =
                    result.decisions().stream()
                            .anyMatch(d -> d.outcome() == DecisionOutcome.AUTO_FIX);
            boolean structuralValid =
                    result.decisions().stream().allMatch(RepairDecision::structuralValid);
            double maxConf =
                    result.verifications().stream()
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

        MetricsSummary summary = AccuracyMetricsCalculator.compute(outcomes);
        AccuracyMetricsCalculator.writeReport(
                Path.of("target/accuracy-report.md"), summary, outcomes);
        assertThat(summary.f1()).isGreaterThanOrEqualTo(0.75);
    }

    @AfterAll
    void verifyReportGenerated() {
        assertThat(outcomes).isNotEmpty();
    }
}
