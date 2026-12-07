/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties.ScanMode;
import com.learning.ai.selfhealingdocs.diff.CandidateBuilder;
import com.learning.ai.selfhealingdocs.diff.ChangeDetectionService;
import com.learning.ai.selfhealingdocs.diff.GitDiffService;
import com.learning.ai.selfhealingdocs.evaluation.AccuracyMetricsCalculator.CaseOutcome;
import com.learning.ai.selfhealingdocs.evaluation.AccuracyMetricsCalculator.MetricsSummary;
import com.learning.ai.selfhealingdocs.evaluation.GoldenCase.Category;
import com.learning.ai.selfhealingdocs.extract.ConfigSchemaExtractor;
import com.learning.ai.selfhealingdocs.extract.JavaCodeExtractor;
import com.learning.ai.selfhealingdocs.linking.ExactLinker;
import com.learning.ai.selfhealingdocs.linking.LinkingEngine;
import com.learning.ai.selfhealingdocs.linking.SemanticLinker;
import com.learning.ai.selfhealingdocs.markdown.MarkdownParser;
import com.learning.ai.selfhealingdocs.model.ArtifactChange;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot;
import com.learning.ai.selfhealingdocs.model.MappingDocument;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate.CandidateRankingResult;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class GoldenDatasetAndMetricsTest {

    @Test
    void shouldValidateAllThirteenGoldenCasesMaterializeJGitAndComputeMetrics(@TempDir Path tempDir)
            throws Exception {
        List<GoldenCase> cases = new GoldenCaseLoader().load("golden-cases.json");
        assertThat(cases).hasSize(13);
        assertThat(cases.stream().filter(c -> c.category() == Category.REAL_DRIFT)).hasSize(2);
        assertThat(cases.stream().filter(c -> c.category() == Category.SEEDED_POSITIVE)).hasSize(5);
        assertThat(cases.stream().filter(c -> c.category() == Category.NEGATIVE)).hasSize(5);
        assertThat(cases.stream().filter(c -> c.category() == Category.EXPECTED_FALSE_NEGATIVE))
                .hasSize(1);

        JavaCodeExtractor codeExtractor = new JavaCodeExtractor();
        ConfigSchemaExtractor configExtractor = new ConfigSchemaExtractor();
        MarkdownParser markdownParser = new MarkdownParser();
        LinkingEngine linkingEngine =
                new LinkingEngine(new ExactLinker(), mock(SemanticLinker.class));
        ChangeDetectionService changeDetector =
                new ChangeDetectionService(codeExtractor, configExtractor);
        JsonMapper jsonMapper = JsonMapper.builder().build();

        List<CaseOutcome> deterministicOutcomes = new ArrayList<>();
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

            SelfHealingProperties props = new SelfHealingProperties();
            props.setMode(ScanMode.PR);
            props.setBaseSha(baseSha);
            props.setHeadSha(headSha);
            props.setSemanticLinkingEnabled(false);

            var codeRes = codeExtractor.extract(repoDir);
            var cfgRes = configExtractor.extract(repoDir);
            List<MarkdownSection> sections = new ArrayList<>();
            for (String rel : gc.headFiles().keySet()) {
                if (rel.endsWith(".md")) {
                    sections.addAll(markdownParser.parse(rel, gc.headFiles().get(rel)));
                }
            }
            var links =
                    linkingEngine.link(
                            codeRes.artifacts(), cfgRes.properties(), sections, new ArrayList<>());
            MappingDocument mapping =
                    new MappingDocument(
                            "1.0.0",
                            "now",
                            baseSha,
                            headSha,
                            codeRes.artifacts(),
                            cfgRes.properties(),
                            sections,
                            links,
                            List.of());

            GitDiffService diffService = new GitDiffService(props, jsonMapper);
            GitDiffSnapshot snapshot = diffService.captureDiff(repoDir, Set.of());
            List<ArtifactChange> changes = changeDetector.detectChanges(snapshot);
            CandidateRankingResult ranking =
                    new CandidateBuilder(props, markdownParser)
                            .buildCandidates(mapping, snapshot, changes);

            boolean detectedCandidate = !ranking.selected().isEmpty();
            if (gc.category() == Category.NEGATIVE && !gc.id().equals("neg-doc-already-updated")) {
                assertThat(detectedCandidate)
                        .as("Negative case %s should be filtered before LLM", gc.id())
                        .isFalse();
            }
            if (gc.category() == Category.EXPECTED_FALSE_NEGATIVE) {
                assertThat(detectedCandidate)
                        .as("Compose port drift case is expected FN outside Java/Spring extractors")
                        .isFalse();
            }

            boolean hasHardEvidence =
                    ranking.selected().stream().anyMatch(c -> !c.hardEvidence().isEmpty());
            deterministicOutcomes.add(
                    new CaseOutcome(
                            gc,
                            hasHardEvidence,
                            false,
                            true,
                            hasHardEvidence ? 0.90 : 0.0,
                            "deterministic-check"));
        }

        MetricsSummary summary = AccuracyMetricsCalculator.compute(deterministicOutcomes);
        assertThat(summary.totalCases()).isEqualTo(13);
        Path reportPath = tempDir.resolve("accuracy-report.md");
        AccuracyMetricsCalculator.writeReport(reportPath, summary, deterministicOutcomes);
        assertThat(Files.readString(reportPath))
                .contains("Aggregate Metrics")
                .contains("expected-fn-docker-compose-port");

        // Verify target-section filtering ignores stale verdicts on non-target sections
        GoldenCase targetCase = cases.getFirst();
        MarkdownSection matchingSec =
                markdownParser
                        .parse(
                                targetCase.targetDocPath(),
                                targetCase.headFiles().get(targetCase.targetDocPath()))
                        .stream()
                        .filter(s -> targetCase.expectedSectionHeading().equals(s.headingText()))
                        .findFirst()
                        .orElseThrow();
        MarkdownSection unrelatedSec =
                new MarkdownSection(
                        "doc:section:other/README.md#other",
                        "other/README.md",
                        2,
                        "Other",
                        "Root > Other",
                        "other",
                        matchingSec.ownSpan(),
                        matchingSec.descendantSpan(),
                        "other",
                        List.of());
        var sectionsById =
                Map.of(
                        matchingSec.id(), matchingSec,
                        unrelatedSec.id(), unrelatedSec);
        var filtered =
                AccuracyMetricsCalculator.filterMatchingVerifications(
                        List.of(
                                new VerificationResult(
                                        "c-unrelated",
                                        unrelatedSec.id(),
                                        true,
                                        0.95,
                                        0.95,
                                        List.of(),
                                        "other",
                                        false,
                                        false),
                                new VerificationResult(
                                        "c-target",
                                        matchingSec.id(),
                                        false,
                                        0.90,
                                        0.90,
                                        List.of(),
                                        "fresh",
                                        false,
                                        false)),
                        sectionsById,
                        targetCase);
        assertThat(filtered).hasSize(1).noneMatch(VerificationResult::stale);
    }
}
