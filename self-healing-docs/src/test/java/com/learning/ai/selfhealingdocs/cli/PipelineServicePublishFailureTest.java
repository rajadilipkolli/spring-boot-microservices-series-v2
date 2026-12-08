/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties.ScanMode;
import com.learning.ai.selfhealingdocs.diff.CandidateBuilder;
import com.learning.ai.selfhealingdocs.diff.ChangeDetectionService;
import com.learning.ai.selfhealingdocs.diff.GitDiffService;
import com.learning.ai.selfhealingdocs.extract.ConfigSchemaExtractor;
import com.learning.ai.selfhealingdocs.extract.JavaCodeExtractor;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher.GitHubPublishException;
import com.learning.ai.selfhealingdocs.linking.ExactLinker;
import com.learning.ai.selfhealingdocs.linking.LinkingEngine;
import com.learning.ai.selfhealingdocs.linking.MappingStore;
import com.learning.ai.selfhealingdocs.linking.SemanticLinker;
import com.learning.ai.selfhealingdocs.markdown.MarkdownParser;
import com.learning.ai.selfhealingdocs.model.GitEventContext;
import com.learning.ai.selfhealingdocs.model.RepairDecision;
import com.learning.ai.selfhealingdocs.model.RepairDecision.DecisionOutcome;
import com.learning.ai.selfhealingdocs.patch.CorrectionGenerator;
import com.learning.ai.selfhealingdocs.patch.CorrectionValidator;
import com.learning.ai.selfhealingdocs.patch.RepairRouter;
import com.learning.ai.selfhealingdocs.patch.SectionPatcher;
import com.learning.ai.selfhealingdocs.patch.StructuralValidator;
import com.learning.ai.selfhealingdocs.report.SummaryWriter;
import com.learning.ai.selfhealingdocs.verify.StalenessVerifier;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kohsuke.github.GHCommit;
import org.kohsuke.github.GHCommitBuilder;
import org.kohsuke.github.GHPullRequest;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GHTree;
import org.kohsuke.github.GHTreeBuilder;
import org.kohsuke.github.GitHub;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.json.JsonMapper;

class PipelineServicePublishFailureTest {

    @Test
    void shouldWriteSummaryAndPreservePartialPrUrlAndExitOneWhenPublishFails(@TempDir Path tempDir)
            throws Exception {
        Path repoDir = tempDir.resolve("repo");
        Files.createDirectories(repoDir.resolve("catalog-service/src/main/resources"));
        String baseSha;
        String headSha;
        try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
            Files.writeString(
                    repoDir.resolve("catalog-service/src/main/resources/application.yml"),
                    "catalog:\n  page-size: 20\n");
            Files.writeString(
                    repoDir.resolve("catalog-service/README.md"),
                    "# Catalog\n\n## Config\n\nDefault `catalog.page-size` is `20`.\n");
            git.add().addFilepattern(".").call();
            baseSha = git.commit().setMessage("base").call().getName();

            Files.writeString(
                    repoDir.resolve("catalog-service/src/main/resources/application.yml"),
                    "catalog:\n  page-size: 50\n");
            git.add().addFilepattern(".").call();
            RevCommit head = git.commit().setMessage("head").call();
            headSha = head.getName();
        }

        Path stepSummary = tempDir.resolve("step_summary.md");
        Path githubOutput = tempDir.resolve("github_output.txt");
        SelfHealingProperties props = new SelfHealingProperties();
        props.setRepoRoot(repoDir.toString());
        props.setOutputDir(".self-healing-docs");
        props.setMode(ScanMode.PR);
        props.setBaseSha(baseSha);
        props.setHeadSha(headSha);
        props.setPrNumber(12);
        props.setSemanticLinkingEnabled(false);

        JsonMapper jsonMapper = JsonMapper.builder().build();
        JavaCodeExtractor codeExtractor = new JavaCodeExtractor();
        ConfigSchemaExtractor configExtractor = new ConfigSchemaExtractor();
        MarkdownParser markdownParser = new MarkdownParser();
        LinkingEngine linkingEngine =
                new LinkingEngine(new ExactLinker(), mock(SemanticLinker.class));
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        @SuppressWarnings("unchecked")
        ObjectProvider<ChatClient.Builder> emptyChatProvider = mock(ObjectProvider.class);

        GitHubPublisher failingPublisher = mock(GitHubPublisher.class);
        when(failingPublisher.publish(any(), any(), anyString()))
                .thenThrow(
                        new GitHubPublishException(
                                "https://github.com/owner/repo/pull/77",
                                new IOException("comment update failed")));

        Map<String, String> env =
                Map.of(
                        "GITHUB_STEP_SUMMARY", stepSummary.toString(),
                        "GITHUB_OUTPUT", githubOutput.toString());
        SummaryWriter summaryWriter = new SummaryWriter(props, env::get);

        PipelineService pipeline =
                new PipelineService(
                        props,
                        codeExtractor,
                        configExtractor,
                        markdownParser,
                        linkingEngine,
                        new MappingStore(jsonMapper),
                        new GitDiffService(props, jsonMapper),
                        new ChangeDetectionService(codeExtractor, configExtractor),
                        new CandidateBuilder(props, markdownParser),
                        new StalenessVerifier(emptyChatProvider, validator),
                        new RepairRouter(
                                props,
                                new CorrectionGenerator(emptyChatProvider, validator),
                                new SectionPatcher(props),
                                new StructuralValidator(),
                                new CorrectionValidator(emptyChatProvider, validator)),
                        failingPublisher,
                        summaryWriter);

        AtomicInteger exitCode = new AtomicInteger(-1);
        ActionRunner runner =
                new ActionRunner(
                        mock(ConfigurableApplicationContext.class), props, pipeline, exitCode::set);
        runner.run(new DefaultApplicationArguments());

        assertThat(exitCode.get()).isEqualTo(1);
        assertThat(repoDir.resolve(".self-healing-docs/report.md")).exists();
        assertThat(Files.readString(stepSummary)).contains("https://github.com/owner/repo/pull/77");
        assertThat(Files.readString(githubOutput))
                .contains("https://github.com/owner/repo/pull/77")
                .contains("report-path<<EOF_");
    }

    @Test
    void gitHubPublisherShouldWrapCommentFailureWithCreatedCorrectionPrUrl() throws Exception {
        SelfHealingProperties props = new SelfHealingProperties();
        GitHub github = mock(GitHub.class);
        GHRepository repo = mock(GHRepository.class);
        GHPullRequest originalPr = mock(GHPullRequest.class);
        GHPullRequest correctionPr = mock(GHPullRequest.class);
        GHCommit headCommit = mock(GHCommit.class);
        GHTree baseTree = mock(GHTree.class);
        GHTreeBuilder treeBuilder = mock(GHTreeBuilder.class);
        GHTree newTree = mock(GHTree.class);
        GHCommitBuilder commitBuilder = mock(GHCommitBuilder.class);
        GHCommit createdCommit = mock(GHCommit.class);

        when(github.getRepository("owner/repo")).thenReturn(repo);
        when(repo.getPullRequest(99)).thenReturn(originalPr);
        when(originalPr.getTitle()).thenReturn("feat: update docs");
        when(repo.getCommit("abcdef1234567")).thenReturn(headCommit);
        when(headCommit.getTree()).thenReturn(baseTree);
        when(baseTree.getSha()).thenReturn("base-tree-sha");
        when(repo.createTree()).thenReturn(treeBuilder);
        when(treeBuilder.baseTree("base-tree-sha")).thenReturn(treeBuilder);
        when(treeBuilder.textEntry(anyString(), anyString(), anyBoolean())).thenReturn(treeBuilder);
        when(treeBuilder.create()).thenReturn(newTree);
        when(newTree.getSha()).thenReturn("new-tree-sha");
        when(repo.createCommit()).thenReturn(commitBuilder);
        when(commitBuilder.message(anyString())).thenReturn(commitBuilder);
        when(commitBuilder.tree("new-tree-sha")).thenReturn(commitBuilder);
        when(commitBuilder.parent("abcdef1234567")).thenReturn(commitBuilder);
        when(commitBuilder.create()).thenReturn(createdCommit);
        when(createdCommit.getSHA1()).thenReturn("commit-sha-1");
        when(repo.getRef(anyString())).thenThrow(new IOException("missing"));
        when(repo.createPullRequest(
                        anyString(),
                        eq("self-healing-docs/fix-pr-99-abcdef1"),
                        eq("feat/catalog"),
                        anyString()))
                .thenReturn(correctionPr);
        when(correctionPr.getHtmlUrl())
                .thenReturn(URI.create("https://github.com/owner/repo/pull/101").toURL());
        when(originalPr.listComments()).thenThrow(new IOException("comment API rate limited"));

        Map<String, String> env =
                Map.of(
                        "GITHUB_TOKEN", "tok",
                        "GITHUB_REPOSITORY", "owner/repo");
        GitHubPublisher publisher =
                new GitHubPublisher(
                        props,
                        JsonMapper.builder().build(),
                        t -> github,
                        mock(GitHubPublisher.AutoMergeClient.class),
                        env::get);

        var ctx =
                new GitEventContext(
                        "0000000",
                        "abcdef1234567",
                        99,
                        false,
                        false,
                        "alice",
                        "feat/catalog",
                        "main",
                        "owner/repo",
                        "owner/repo");
        var decisions =
                List.of(
                        new RepairDecision(
                                "c1",
                                "sec-1",
                                "README.md",
                                DecisionOutcome.AUTO_FIX,
                                0.9,
                                true,
                                0.1,
                                List.of(),
                                "Fix",
                                "p",
                                "f",
                                ""));

        assertThatThrownBy(() -> publisher.publish(ctx, decisions, "summary"))
                .isInstanceOf(GitHubPublishException.class)
                .satisfies(ex ->
                        assertThat(((GitHubPublishException) ex).correctionPrUrl())
                                .isEqualTo("https://github.com/owner/repo/pull/101"));
    }
}
