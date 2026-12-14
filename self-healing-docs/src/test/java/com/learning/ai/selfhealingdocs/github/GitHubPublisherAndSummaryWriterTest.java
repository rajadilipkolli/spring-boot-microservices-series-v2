/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties.MergeMethod;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher.AutoMergeClient;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher.PublishResult;
import com.learning.ai.selfhealingdocs.linking.StableIdFactory;
import com.learning.ai.selfhealingdocs.model.ArtifactChange.ChangeType;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic.DiagnosticSeverity;
import com.learning.ai.selfhealingdocs.model.GitEventContext;
import com.learning.ai.selfhealingdocs.model.MappingDocument;
import com.learning.ai.selfhealingdocs.model.RepairDecision;
import com.learning.ai.selfhealingdocs.model.RepairDecision.ComplexityReason;
import com.learning.ai.selfhealingdocs.model.RepairDecision.DecisionOutcome;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate.CandidateRankingResult;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate.SkippedCandidate;
import com.learning.ai.selfhealingdocs.report.SummaryWriter;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kohsuke.github.GHCommit;
import org.kohsuke.github.GHCommitBuilder;
import org.kohsuke.github.GHCommitPointer;
import org.kohsuke.github.GHIssueComment;
import org.kohsuke.github.GHIssueState;
import org.kohsuke.github.GHPullRequest;
import org.kohsuke.github.GHPullRequestQueryBuilder;
import org.kohsuke.github.GHRef;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GHTree;
import org.kohsuke.github.GHTreeBuilder;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.PagedIterable;
import org.kohsuke.github.PagedIterator;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import tools.jackson.databind.json.JsonMapper;

class GitHubPublisherAndSummaryWriterTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void shouldCommitOnceTargetHeadBranchUpdateMarkerAndHandleAutoMergePolicy() throws Exception {
        SelfHealingProperties props = new SelfHealingProperties();
        props.setAutoMerge(true);
        props.setMergeMethod(MergeMethod.SQUASH);

        GitHub github = mock(GitHub.class);
        GHRepository repo = mock(GHRepository.class);
        GHPullRequest originalPr = mock(GHPullRequest.class);
        GHCommitPointer originalPrHead = mock(GHCommitPointer.class);
        when(originalPr.getHead()).thenReturn(originalPrHead);
        when(originalPrHead.getRef()).thenReturn("feat/original");
        GHPullRequest correctionPr = mock(GHPullRequest.class);
        GHCommit headCommit = mock(GHCommit.class);
        GHTree baseTree = mock(GHTree.class);
        GHTreeBuilder treeBuilder = mock(GHTreeBuilder.class);
        GHTree newTree = mock(GHTree.class);
        GHCommitBuilder commitBuilder = mock(GHCommitBuilder.class);
        GHCommit createdCommit = mock(GHCommit.class);
        GHIssueComment existingComment = mock(GHIssueComment.class);

        when(github.getRepository("owner/repo")).thenReturn(repo);
        when(repo.getPullRequest(99)).thenReturn(originalPr);
        when(originalPr.getTitle()).thenReturn("feat: update catalog API");
        when(repo.getCommit("abcdef1234567")).thenReturn(headCommit);
        when(headCommit.getTree()).thenReturn(baseTree);
        when(baseTree.getSha()).thenReturn("base-tree-sha");
        when(repo.createTree()).thenReturn(treeBuilder);
        when(treeBuilder.baseTree("base-tree-sha")).thenReturn(treeBuilder);
        when(treeBuilder.add(anyString(), anyString(), anyBoolean())).thenReturn(treeBuilder);
        when(treeBuilder.create()).thenReturn(newTree);
        when(newTree.getSha()).thenReturn("new-tree-sha");
        when(repo.createCommit()).thenReturn(commitBuilder);
        when(commitBuilder.message(anyString())).thenReturn(commitBuilder);
        when(commitBuilder.tree("new-tree-sha")).thenReturn(commitBuilder);
        when(commitBuilder.parent("abcdef1234567")).thenReturn(commitBuilder);
        when(commitBuilder.create()).thenReturn(createdCommit);
        when(createdCommit.getSHA1()).thenReturn("commit-sha-1");
        when(repo.getRef(anyString())).thenThrow(new IOException("not found"));
        when(repo.createPullRequest(
                        anyString(),
                        eq("self-healing-docs/fix-pr-99-abcdef1"),
                        eq("feat/original"),
                        anyString()))
                .thenReturn(correctionPr);
        when(correctionPr.getNodeId()).thenReturn("PR_node_123");
        when(correctionPr.getHtmlUrl())
                .thenReturn(URI.create("https://github.com/owner/repo/pull/100").toURL());

        @SuppressWarnings("unchecked")
        PagedIterable<GHIssueComment> comments = mock(PagedIterable.class);
        @SuppressWarnings("unchecked")
        PagedIterator<GHIssueComment> iterator = mock(PagedIterator.class);
        when(originalPr.listComments()).thenReturn(comments);
        when(comments.iterator()).thenReturn(iterator);
        when(iterator.hasNext()).thenReturn(true, false);
        when(iterator.next()).thenReturn(existingComment);
        when(existingComment.getBody())
                .thenReturn(GitHubPublisher.SELF_HEALING_DOCS_MARKER + "\nold");

        AutoMergeClient autoMerge = mock(AutoMergeClient.class);
        doThrow(new IOException("Auto-merge is not allowed"))
                .when(autoMerge)
                .enableAutoMerge("tok", "PR_node_123", MergeMethod.SQUASH);

        Map<String, String> env =
                Map.of(
                        "GITHUB_TOKEN", "tok",
                        "GITHUB_REPOSITORY", "owner/repo");
        GitHubPublisher publisher =
                new GitHubPublisher(props, jsonMapper, t -> github, autoMerge, env::get);

        GitEventContext ctx =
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

        List<RepairDecision> decisions =
                List.of(
                        new RepairDecision(
                                "c1",
                                "sec-1",
                                "catalog-service/README.md",
                                DecisionOutcome.AUTO_FIX,
                                0.92,
                                true,
                                0.1,
                                List.of(),
                                "Updated endpoint path",
                                "patched",
                                "# updated readme",
                                ""),
                        new RepairDecision(
                                "c2",
                                "sec-2",
                                "api-gateway/ReadMe.md",
                                DecisionOutcome.AUTO_FIX,
                                0.89,
                                true,
                                0.1,
                                List.of(),
                                "Updated timeout",
                                "patched2",
                                "# updated gateway",
                                ""),
                        new RepairDecision(
                                "c3",
                                "sec-3",
                                "ReadMe.md",
                                DecisionOutcome.HUMAN_REVIEW,
                                0.60,
                                true,
                                0.2,
                                List.of(ComplexityReason.MERMAID_EDIT),
                                "Mermaid needs review",
                                "",
                                "",
                                "<!-- TODO(self-healing-docs): review -->"));

        PublishResult result = publisher.publish(ctx, decisions, "Summary body");

        assertThat(result.skippedByGuard()).isFalse();
        assertThat(result.correctionPrUrl()).isEqualTo("https://github.com/owner/repo/pull/100");
        assertThat(result.commentUpdated()).isTrue();

        verify(treeBuilder).add("catalog-service/README.md", "# updated readme", false);
        verify(treeBuilder).add("api-gateway/ReadMe.md", "# updated gateway", false);
        verify(commitBuilder, times(1)).create();
        verify(repo).createRef("refs/heads/self-healing-docs/fix-pr-99-abcdef1", "commit-sha-1");
        verify(autoMerge).enableAutoMerge("tok", "PR_node_123", MergeMethod.SQUASH);
        verify(existingComment).update(anyString());
        verify(originalPr, never()).comment(anyString());
    }

    @Test
    void shouldReuseExistingOpenCorrectionPrAndRunAutoMergeWithoutCreatingDuplicate()
            throws Exception {
        SelfHealingProperties props = new SelfHealingProperties();
        props.setAutoMerge(true);
        props.setMergeMethod(MergeMethod.SQUASH);

        GitHub github = mock(GitHub.class);
        GHRepository repo = mock(GHRepository.class);
        GHPullRequest originalPr = mock(GHPullRequest.class);
        GHPullRequest existingCorrectionPr = mock(GHPullRequest.class);
        GHCommit headCommit = mock(GHCommit.class);
        GHTree baseTree = mock(GHTree.class);
        GHTreeBuilder treeBuilder = mock(GHTreeBuilder.class);
        GHTree newTree = mock(GHTree.class);
        GHCommitBuilder commitBuilder = mock(GHCommitBuilder.class);
        GHCommit createdCommit = mock(GHCommit.class);
        GHRef existingRef = mock(GHRef.class);
        GHPullRequestQueryBuilder queryBuilder = mock(GHPullRequestQueryBuilder.class);

        when(github.getRepository("owner/repo")).thenReturn(repo);
        when(repo.getOwnerName()).thenReturn("owner");
        when(repo.getPullRequest(99)).thenReturn(originalPr);
        when(originalPr.getTitle()).thenReturn("feat: update catalog API");
        when(repo.getCommit("abcdef1234567")).thenReturn(headCommit);
        when(headCommit.getTree()).thenReturn(baseTree);
        when(baseTree.getSha()).thenReturn("base-tree-sha");
        when(repo.createTree()).thenReturn(treeBuilder);
        when(treeBuilder.baseTree("base-tree-sha")).thenReturn(treeBuilder);
        when(treeBuilder.add(anyString(), anyString(), anyBoolean())).thenReturn(treeBuilder);
        when(treeBuilder.create()).thenReturn(newTree);
        when(newTree.getSha()).thenReturn("new-tree-sha");
        when(repo.createCommit()).thenReturn(commitBuilder);
        when(commitBuilder.message(anyString())).thenReturn(commitBuilder);
        when(commitBuilder.tree("new-tree-sha")).thenReturn(commitBuilder);
        when(commitBuilder.parent("abcdef1234567")).thenReturn(commitBuilder);
        when(commitBuilder.create()).thenReturn(createdCommit);
        when(createdCommit.getSHA1()).thenReturn("commit-sha-2");
        when(repo.getRef("heads/self-healing-docs/fix-pr-99-abcdef1")).thenReturn(existingRef);

        when(repo.queryPullRequests()).thenReturn(queryBuilder);
        when(queryBuilder.state(GHIssueState.OPEN)).thenReturn(queryBuilder);
        when(queryBuilder.head("owner:self-healing-docs/fix-pr-99-abcdef1"))
                .thenReturn(queryBuilder);
        when(queryBuilder.base("feat/catalog")).thenReturn(queryBuilder);
        @SuppressWarnings("unchecked")
        PagedIterable<GHPullRequest> prList = mock(PagedIterable.class);
        @SuppressWarnings("unchecked")
        PagedIterator<GHPullRequest> prIterator = mock(PagedIterator.class);
        when(queryBuilder.list()).thenReturn(prList);
        when(prList.iterator()).thenReturn(prIterator);
        when(prIterator.hasNext()).thenReturn(true, false);
        when(prIterator.next()).thenReturn(existingCorrectionPr);
        when(existingCorrectionPr.getNodeId()).thenReturn("PR_existing_100");
        when(existingCorrectionPr.getHtmlUrl())
                .thenReturn(URI.create("https://github.com/owner/repo/pull/100").toURL());

        @SuppressWarnings("unchecked")
        PagedIterable<GHIssueComment> comments = mock(PagedIterable.class);
        @SuppressWarnings("unchecked")
        PagedIterator<GHIssueComment> commentIterator = mock(PagedIterator.class);
        when(originalPr.listComments()).thenReturn(comments);
        when(comments.iterator()).thenReturn(commentIterator);
        when(commentIterator.hasNext()).thenReturn(false);

        AutoMergeClient autoMerge = mock(AutoMergeClient.class);
        Map<String, String> env =
                Map.of(
                        "GITHUB_TOKEN", "tok",
                        "GITHUB_REPOSITORY", "owner/repo");
        GitHubPublisher publisher =
                new GitHubPublisher(props, jsonMapper, t -> github, autoMerge, env::get);

        GitEventContext ctx =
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
        List<RepairDecision> decisions =
                List.of(
                        new RepairDecision(
                                "c1",
                                "sec-1",
                                "catalog-service/README.md",
                                DecisionOutcome.AUTO_FIX,
                                0.92,
                                true,
                                0.1,
                                List.of(),
                                "Updated endpoint path",
                                "patched",
                                "# updated readme",
                                ""));

        PublishResult result = publisher.publish(ctx, decisions, "Summary body");

        assertThat(result.correctionPrUrl()).isEqualTo("https://github.com/owner/repo/pull/100");
        assertThat(result.commentUpdated()).isTrue();
        verify(existingRef).updateTo("commit-sha-2", true);
        verify(repo, never()).createPullRequest(anyString(), anyString(), anyString(), anyString());
        verify(autoMerge).enableAutoMerge("tok", "PR_existing_100", MergeMethod.SQUASH);
        verify(originalPr)
                .comment(ArgumentMatchers.contains("https://github.com/owner/repo/pull/100"));
    }

    @Test
    void shouldSkipCorrectionPrWhenPatchedTreeMatchesBaseTree() throws Exception {
        SelfHealingProperties props = new SelfHealingProperties();
        GitHub github = mock(GitHub.class);
        GHRepository repo = mock(GHRepository.class);
        GHCommit headCommit = mock(GHCommit.class);
        GHTree baseTree = mock(GHTree.class);
        GHTreeBuilder treeBuilder = mock(GHTreeBuilder.class);
        GHTree newTree = mock(GHTree.class);

        when(github.getRepository("owner/repo")).thenReturn(repo);
        when(repo.getCommit("abcdef1234567")).thenReturn(headCommit);
        when(headCommit.getTree()).thenReturn(baseTree);
        when(baseTree.getSha()).thenReturn("base-tree-sha");
        when(repo.createTree()).thenReturn(treeBuilder);
        when(treeBuilder.baseTree("base-tree-sha")).thenReturn(treeBuilder);
        when(treeBuilder.add(anyString(), anyString(), anyBoolean())).thenReturn(treeBuilder);
        when(treeBuilder.create()).thenReturn(newTree);
        when(newTree.getSha()).thenReturn("base-tree-sha");

        Map<String, String> env =
                Map.of(
                        "GITHUB_TOKEN", "tok",
                        "GITHUB_REPOSITORY", "owner/repo");
        GitHubPublisher publisher =
                new GitHubPublisher(
                        props, jsonMapper, t -> github, mock(AutoMergeClient.class), env::get);
        GitEventContext ctx =
                new GitEventContext(
                        "abcdef1234567",
                        "abcdef1234567",
                        null,
                        true,
                        false,
                        "alice",
                        "main",
                        null,
                        null,
                        "owner/repo");
        List<RepairDecision> autoFixOnlyDecisions =
                List.of(
                        new RepairDecision(
                                "c1",
                                "sec-1",
                                "README.md",
                                DecisionOutcome.AUTO_FIX,
                                0.92,
                                true,
                                0.1,
                                List.of(),
                                "Updated documentation",
                                "patched",
                                "# updated readme",
                                ""));

        PublishResult result = publisher.publish(ctx, autoFixOnlyDecisions, "");

        assertThat(result.correctionPrUrl()).isEmpty();
        verify(headCommit).getTree();
        verify(repo, never()).createCommit();
        verify(repo, never()).createPullRequest(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldRespectForkAndBotAndBranchPrefixGuards() throws Exception {
        SelfHealingProperties props = new SelfHealingProperties();
        GitHub github = mock(GitHub.class);
        AutoMergeClient autoMerge = mock(AutoMergeClient.class);
        GitHubPublisher publisher =
                new GitHubPublisher(props, jsonMapper, t -> github, autoMerge, k -> "tok");

        var botCtx =
                new GitEventContext(
                        "b",
                        "h",
                        1,
                        false,
                        false,
                        "github-actions[bot]",
                        "feat",
                        "main",
                        "o/r",
                        "o/r");
        assertThat(publisher.publish(botCtx, List.of(), "").skippedByGuard()).isTrue();

        var prefixCtx =
                new GitEventContext(
                        "b",
                        "h",
                        1,
                        false,
                        false,
                        "alice",
                        "self-healing-docs/fix-pr-1",
                        "main",
                        "o/r",
                        "o/r");
        assertThat(publisher.publish(prefixCtx, List.of(), "").skippedByGuard()).isTrue();

        var forkCtx =
                new GitEventContext(
                        "b", "h", 1, false, true, "alice", "feat", "main", "fork/r", "o/r");
        PublishResult forkRes = publisher.publish(forkCtx, List.of(), "");
        assertThat(forkRes.skippedByGuard()).isTrue();
        assertThat(forkRes.forkSummaryOnly()).isTrue();
        verifyNoInteractions(github, autoMerge);
    }

    @Test
    void shouldSkipTagBeforeConnectingToGitHub() throws Exception {
        GitHubPublisher.GitHubClientFactory factory =
                mock(GitHubPublisher.GitHubClientFactory.class);
        GitHubPublisher publisher =
                new GitHubPublisher(
                        new SelfHealingProperties(),
                        jsonMapper,
                        factory,
                        mock(AutoMergeClient.class),
                        Map.of("GITHUB_TOKEN", "tok", "GITHUB_REPOSITORY", "owner/repo")::get);
        var tag =
                new GitEventContext(
                        "b",
                        "h",
                        null,
                        true,
                        false,
                        "alice",
                        "release/v1",
                        null,
                        null,
                        "owner/repo",
                        true);

        PublishResult result = publisher.publish(tag, List.of(), "");
        assertThat(result.skippedByGuard()).isTrue();
        assertThat(result.guardReason()).contains("tag", "release/v1");
        verify(factory, never()).connect(anyString());
    }

    @Test
    void shouldReuseBranchCorrectionPrAndRefreshReviewsWithoutCollidingWithOtherBranches()
            throws Exception {
        SelfHealingProperties props = new SelfHealingProperties();
        GitHub github = mock(GitHub.class);
        GHRepository repo = mock(GHRepository.class);
        GHPullRequest correctionPr = mock(GHPullRequest.class);
        GHCommit headCommit = mock(GHCommit.class);
        GHTree baseTree = mock(GHTree.class);
        GHTreeBuilder treeBuilder = mock(GHTreeBuilder.class);
        GHTree newTree = mock(GHTree.class);
        GHCommitBuilder commitBuilder = mock(GHCommitBuilder.class);
        GHCommit createdCommit = mock(GHCommit.class);

        when(github.getRepository("owner/repo")).thenReturn(repo);
        when(repo.getCommit("abcdef1234567")).thenReturn(headCommit);
        when(headCommit.getTree()).thenReturn(baseTree);
        when(baseTree.getSha()).thenReturn("base-tree-sha");
        when(repo.createTree()).thenReturn(treeBuilder);
        when(treeBuilder.baseTree("base-tree-sha")).thenReturn(treeBuilder);
        when(treeBuilder.add(anyString(), anyString(), anyBoolean())).thenReturn(treeBuilder);
        when(treeBuilder.create()).thenReturn(newTree);
        when(newTree.getSha()).thenReturn("new-tree-sha");
        when(repo.createCommit()).thenReturn(commitBuilder);
        when(commitBuilder.message(anyString())).thenReturn(commitBuilder);
        when(commitBuilder.tree("new-tree-sha")).thenReturn(commitBuilder);
        when(commitBuilder.parent("abcdef1234567")).thenReturn(commitBuilder);
        when(commitBuilder.create()).thenReturn(createdCommit);
        when(createdCommit.getSHA1()).thenReturn("commit-sha-branch");
        GHRef existingRef = mock(GHRef.class);
        when(repo.getRef(anyString())).thenReturn(null, existingRef, existingRef, null);
        when(repo.createPullRequest(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(correctionPr);

        GHPullRequestQueryBuilder queryBuilder = mock(GHPullRequestQueryBuilder.class);
        when(repo.queryPullRequests()).thenReturn(null, queryBuilder, queryBuilder, null);
        when(queryBuilder.state(GHIssueState.OPEN)).thenReturn(queryBuilder);
        when(queryBuilder.head(anyString())).thenReturn(queryBuilder);
        when(queryBuilder.base("release/v1")).thenReturn(queryBuilder);
        @SuppressWarnings("unchecked")
        PagedIterable<GHPullRequest> prList = mock(PagedIterable.class);
        @SuppressWarnings("unchecked")
        PagedIterator<GHPullRequest> prIterator = mock(PagedIterator.class);
        when(queryBuilder.list()).thenReturn(prList);
        when(prList.iterator()).thenReturn(prIterator);
        when(prIterator.hasNext()).thenReturn(true);
        when(prIterator.next()).thenReturn(correctionPr);
        when(correctionPr.getHtmlUrl())
                .thenReturn(URI.create("https://github.com/owner/repo/pull/205").toURL());

        Map<String, String> env =
                Map.of(
                        "GITHUB_TOKEN", "tok",
                        "GITHUB_REPOSITORY", "owner/repo");
        GitHubPublisher publisher =
                new GitHubPublisher(
                        props, jsonMapper, t -> github, mock(AutoMergeClient.class), env::get);

        GitEventContext workflowDispatchCtx =
                new GitEventContext(
                        "abcdef1234567",
                        "abcdef1234567",
                        null,
                        true,
                        false,
                        "rajadilipkolli",
                        "release/v1",
                        null,
                        null,
                        "owner/repo");

        List<RepairDecision> decisions =
                List.of(
                        new RepairDecision(
                                "c1",
                                "sec-1",
                                "self-healing-docs/README.md",
                                DecisionOutcome.AUTO_FIX,
                                0.95,
                                true,
                                0.05,
                                List.of(),
                                "Updated default",
                                "patched",
                                "# updated readme",
                                ""));

        PublishResult result = publisher.publish(workflowDispatchCtx, decisions, "Summary");

        assertThat(result.skippedByGuard()).isFalse();
        assertThat(result.correctionPrUrl()).isEqualTo("https://github.com/owner/repo/pull/205");
        assertThat(result.commentUpdated()).isFalse();
        RepairDecision review =
                new RepairDecision(
                        "c2",
                        "needs-review",
                        "README.md",
                        DecisionOutcome.HUMAN_REVIEW,
                        0.5,
                        true,
                        0.1,
                        List.of(),
                        "Review this change",
                        "",
                        "",
                        "");
        assertThat(
                        publisher
                                .publish(
                                        workflowDispatchCtx,
                                        List.of(decisions.getFirst(), review),
                                        "")
                                .correctionPrUrl())
                .isEqualTo(result.correctionPrUrl());
        assertThat(publisher.publish(workflowDispatchCtx, decisions, "").correctionPrUrl())
                .isEqualTo(result.correctionPrUrl());

        ArgumentCaptor<String> bodies = ArgumentCaptor.forClass(String.class);
        verify(correctionPr, times(2)).setBody(bodies.capture());
        assertThat(bodies.getAllValues().getFirst()).contains("needs-review", "Review this change");
        assertThat(bodies.getAllValues().getLast())
                .contains("sec-1")
                .doesNotContain("needs-review", "Human Review Required");

        var otherBranch =
                new GitEventContext(
                        "abcdef1234567",
                        "abcdef1234567",
                        null,
                        true,
                        false,
                        "alice",
                        "release-v1",
                        null,
                        null,
                        "owner/repo");
        publisher.publish(otherBranch, decisions, "");

        verify(repo, never()).getPullRequest(ArgumentMatchers.anyInt());
        verify(repo).createPullRequest(anyString(), anyString(), eq("release/v1"), anyString());
        verify(repo).createPullRequest(anyString(), anyString(), eq("release-v1"), anyString());
        verify(existingRef, times(2)).updateTo("commit-sha-branch", true);
        ArgumentCaptor<String> refs = ArgumentCaptor.forClass(String.class);
        verify(repo, times(4)).getRef(refs.capture());
        assertThat(refs.getAllValues().subList(0, 3)).containsOnly(refs.getAllValues().getFirst());
        assertThat(refs.getAllValues().getFirst()).isNotEqualTo(refs.getValue());
    }

    @Test
    void shouldOpenCorrectionPrAgainstBranchWhenPrNumberIsNull() throws Exception {
        SelfHealingProperties props = new SelfHealingProperties();
        GitHub github = mock(GitHub.class);
        GHRepository repo = mock(GHRepository.class);
        GHPullRequest correctionPr = mock(GHPullRequest.class);
        GHCommit headCommit = mock(GHCommit.class);
        GHTree baseTree = mock(GHTree.class);
        GHTreeBuilder treeBuilder = mock(GHTreeBuilder.class);
        GHTree newTree = mock(GHTree.class);
        GHCommitBuilder commitBuilder = mock(GHCommitBuilder.class);
        GHCommit createdCommit = mock(GHCommit.class);

        when(github.getRepository("owner/repo")).thenReturn(repo);
        when(repo.getCommit("abcdef1234567")).thenReturn(headCommit);
        when(headCommit.getTree()).thenReturn(baseTree);
        when(baseTree.getSha()).thenReturn("base-tree-sha");
        when(repo.createTree()).thenReturn(treeBuilder);
        when(treeBuilder.baseTree("base-tree-sha")).thenReturn(treeBuilder);
        when(treeBuilder.add(anyString(), anyString(), anyBoolean())).thenReturn(treeBuilder);
        when(treeBuilder.create()).thenReturn(newTree);
        when(newTree.getSha()).thenReturn("new-tree-sha");
        when(repo.createCommit()).thenReturn(commitBuilder);
        when(commitBuilder.message(anyString())).thenReturn(commitBuilder);
        when(commitBuilder.tree("new-tree-sha")).thenReturn(commitBuilder);
        when(commitBuilder.parent("abcdef1234567")).thenReturn(commitBuilder);
        when(commitBuilder.create()).thenReturn(createdCommit);
        when(createdCommit.getSHA1()).thenReturn("commit-sha-branch");
        when(repo.getRef(anyString())).thenThrow(new IOException("not found"));
        when(repo.createPullRequest(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(correctionPr);
        when(correctionPr.getHtmlUrl())
                .thenReturn(URI.create("https://github.com/owner/repo/pull/205").toURL());

        Map<String, String> env =
                Map.of(
                        "GITHUB_TOKEN", "tok",
                        "GITHUB_REPOSITORY", "owner/repo");
        GitHubPublisher publisher =
                new GitHubPublisher(
                        props, jsonMapper, t -> github, mock(AutoMergeClient.class), env::get);

        GitEventContext workflowDispatchCtx =
                new GitEventContext(
                        "abcdef1234567",
                        "abcdef1234567",
                        null,
                        true,
                        false,
                        "rajadilipkolli",
                        "main",
                        null,
                        null,
                        "owner/repo");

        List<RepairDecision> decisions =
                List.of(
                        new RepairDecision(
                                "c1",
                                "sec-1",
                                "self-healing-docs/README.md",
                                DecisionOutcome.AUTO_FIX,
                                0.95,
                                true,
                                0.05,
                                List.of(),
                                "Updated default",
                                "patched",
                                "# updated readme",
                                ""));

        PublishResult result = publisher.publish(workflowDispatchCtx, decisions, "Summary");

        assertThat(result.skippedByGuard()).isFalse();
        assertThat(result.correctionPrUrl()).isEqualTo("https://github.com/owner/repo/pull/205");
        assertThat(result.commentUpdated()).isFalse();
        verify(repo, never()).getPullRequest(ArgumentMatchers.anyInt());
        ArgumentCaptor<String> branchName = ArgumentCaptor.forClass(String.class);
        verify(repo)
                .createPullRequest(
                        eq("docs(self-healing): update stale documentation for main"),
                        branchName.capture(),
                        eq("main"),
                        anyString());
        String expectedBranchName =
                "self-healing-docs/fix-" + StableIdFactory.contentHash("main") + "-abcdef1";
        assertThat(branchName.getValue()).isEqualTo(expectedBranchName);
        verify(repo).createRef("refs/heads/" + expectedBranchName, "commit-sha-branch");
    }

    @Test
    void shouldWriteReportStepSummaryAndFiveDelimitedOutputs(@TempDir Path tempDir)
            throws IOException {
        Path stepSummary = tempDir.resolve("step_summary.md");
        Path githubOutput = tempDir.resolve("github_output.txt");

        SelfHealingProperties props = new SelfHealingProperties();
        props.setOutputDir("out");
        Map<String, String> env =
                Map.of(
                        "GITHUB_STEP_SUMMARY", stepSummary.toString(),
                        "GITHUB_OUTPUT", githubOutput.toString());
        SummaryWriter writer = new SummaryWriter(props, env::get);

        MappingDocument mapping =
                new MappingDocument(
                        "1.0.0",
                        "now",
                        "base",
                        "head",
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(
                                new ExtractionDiagnostic(
                                        DiagnosticSeverity.WARNING,
                                        "JavaCodeExtractor",
                                        "Broken.java",
                                        3,
                                        "Parse warning")));
        CandidateRankingResult ranking =
                new CandidateRankingResult(
                        List.of(),
                        List.of(
                                new SkippedCandidate(
                                        "sec-99",
                                        "art-99",
                                        ChangeType.FEATURE,
                                        100.0,
                                        "Exceeded max-sections")));
        List<RepairDecision> decisions =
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
                                "ok",
                                "p",
                                "f",
                                ""));
        PublishResult publishResult =
                new PublishResult(false, false, "https://github.com/o/r/pull/5", true, null);

        Path reportPath =
                writer.write(
                        tempDir, mapping, List.of(), ranking, List.of(), decisions, publishResult);

        assertThat(reportPath).exists();
        String report = Files.readString(reportPath);
        assertThat(report)
                .contains("Skipped Candidates")
                .contains("sec-99")
                .contains("Extraction Diagnostics")
                .contains("Broken.java:3");
        assertThat(Files.readString(stepSummary)).contains("Self-Healing Docs Analysis Report");
        String outputText = Files.readString(githubOutput);
        assertThat(outputText)
                .contains("stale-count<<EOF_")
                .contains("autofix-count<<EOF_")
                .contains("review-count<<EOF_")
                .contains("correction-pr-url<<EOF_")
                .contains("https://github.com/o/r/pull/5")
                .contains("report-path<<EOF_");
    }
}
