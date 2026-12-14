/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.github;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties.MergeMethod;
import com.learning.ai.selfhealingdocs.linking.StableIdFactory;
import com.learning.ai.selfhealingdocs.model.GitEventContext;
import com.learning.ai.selfhealingdocs.model.RepairDecision;
import com.learning.ai.selfhealingdocs.model.RepairDecision.DecisionOutcome;
import com.learning.ai.selfhealingdocs.patch.SectionPatcher;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.kohsuke.github.GHCommit;
import org.kohsuke.github.GHIssueComment;
import org.kohsuke.github.GHIssueState;
import org.kohsuke.github.GHPullRequest;
import org.kohsuke.github.GHPullRequestQueryBuilder;
import org.kohsuke.github.GHRef;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GHTree;
import org.kohsuke.github.GHTreeBuilder;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.GitHubBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes guarded auto-fix PRs (one tree-builder commit targeting the original PR head branch),
 * optional auto-merge, and a single upsertable {@code SELF_HEALING_DOCS_MARKER} review comment.
 */
@Service
public class GitHubPublisher {

    public static final String SELF_HEALING_DOCS_MARKER = "<!-- SELF_HEALING_DOCS_MARKER -->";
    public static final String CORRECTION_BRANCH_PREFIX = "self-healing-docs/";
    public static final String CORRECTION_PR_TITLE_PREFIX = "docs(self-healing):";

    private static final Logger LOGGER = LoggerFactory.getLogger(GitHubPublisher.class);

    @FunctionalInterface
    public interface GitHubClientFactory {
        GitHub connect(String token) throws IOException;
    }

    @FunctionalInterface
    public interface AutoMergeClient {
        void enableAutoMerge(String token, String pullRequestNodeId, MergeMethod mergeMethod)
                throws IOException;
    }

    public static final class GitHubPublishException extends IOException {

        private final String correctionPrUrl;

        public GitHubPublishException(String correctionPrUrl, Throwable cause) {
            super(cause != null ? cause.getMessage() : "GitHub publishing failed", cause);
            this.correctionPrUrl = correctionPrUrl == null ? "" : correctionPrUrl;
        }

        public String correctionPrUrl() {
            return correctionPrUrl;
        }
    }

    public record PublishResult(
            boolean skippedByGuard,
            boolean forkSummaryOnly,
            String correctionPrUrl,
            boolean commentUpdated,
            String guardReason) {}

    private final SelfHealingProperties properties;
    private final JsonMapper jsonMapper;
    private final GitHubClientFactory clientFactory;
    private final AutoMergeClient autoMergeClient;
    private final UnaryOperator<String> envLookup;

    @Autowired
    public GitHubPublisher(SelfHealingProperties properties, JsonMapper jsonMapper) {
        this(
                properties,
                jsonMapper,
                token -> new GitHubBuilder().withOAuthToken(token).build(),
                new GraphQlAutoMergeClient(jsonMapper),
                System::getenv);
    }

    public GitHubPublisher(
            SelfHealingProperties properties,
            JsonMapper jsonMapper,
            GitHubClientFactory clientFactory,
            AutoMergeClient autoMergeClient,
            UnaryOperator<String> envLookup) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.clientFactory = clientFactory;
        this.autoMergeClient = autoMergeClient;
        this.envLookup = envLookup;
    }

    public PublishResult publish(
            GitEventContext context, List<RepairDecision> decisions, String summaryCommentBody)
            throws IOException {
        if (context == null) {
            return new PublishResult(true, false, "", false, "No GitEventContext available");
        }
        if (context.headTag()) {
            return new PublishResult(
                    true,
                    false,
                    "",
                    false,
                    "Correction PR requires a branch; selected ref is tag " + context.headRef());
        }
        if (isBotActor(context.actor())) {
            return new PublishResult(
                    true, false, "", false, "Loop guard: bot actor " + context.actor());
        }
        if (context.headRef() != null && context.headRef().startsWith(CORRECTION_BRANCH_PREFIX)) {
            return new PublishResult(
                    true, false, "", false, "Loop guard: correction branch " + context.headRef());
        }
        String prTitle = readPrTitleFromEvent();
        if (prTitle != null && prTitle.startsWith(CORRECTION_PR_TITLE_PREFIX)) {
            return new PublishResult(
                    true, false, "", false, "Loop guard: correction PR title prefix");
        }
        if (context.forkPr()) {
            LOGGER.info("Fork PR detected; publishing step summary only");
            return new PublishResult(true, true, "", false, "Fork PR: step summary only");
        }

        String token = envLookup.apply("GITHUB_TOKEN");
        String repoName = resolveRepositoryName(context);
        if (!hasText(token) || !hasText(repoName)) {
            return new PublishResult(
                    true, false, "", false, "Missing GITHUB_TOKEN or repository name");
        }

        List<RepairDecision> autoFixes =
                decisions.stream().filter(d -> d.outcome() == DecisionOutcome.AUTO_FIX).toList();
        List<RepairDecision> humanReviews =
                decisions.stream()
                        .filter(d -> d.outcome() == DecisionOutcome.HUMAN_REVIEW)
                        .toList();

        if (context.prNumber() == null && autoFixes.isEmpty()) {
            return new PublishResult(
                    false, false, "", false, "No PR context and no auto-fix decisions to publish");
        }

        GitHub github = clientFactory.connect(token);
        GHRepository repo = github.getRepository(repoName);

        if (context.prNumber() == null) {
            String targetBranch =
                    hasText(context.headRef()) ? context.headRef() : repo.getDefaultBranch();
            if (!hasText(targetBranch)) {
                return new PublishResult(
                        true, false, "", false, "Missing target branch for correction PR");
            }
            if (targetBranch.startsWith(CORRECTION_BRANCH_PREFIX)) {
                return new PublishResult(
                        true, false, "", false, "Loop guard: correction branch " + targetBranch);
            }
            String correctionPrUrl =
                    openCorrectionPr(token, repo, context, targetBranch, autoFixes, humanReviews);
            return new PublishResult(false, false, correctionPrUrl, false, null);
        }

        GHPullRequest originalPr = repo.getPullRequest(context.prNumber());

        if (originalPr.getTitle() != null
                && originalPr.getTitle().startsWith(CORRECTION_PR_TITLE_PREFIX)) {
            return new PublishResult(
                    true, false, "", false, "Loop guard: correction PR title prefix");
        }

        String prHeadRef = originalPr.getHead() != null ? originalPr.getHead().getRef() : null;
        String targetBranch = hasText(prHeadRef) ? prHeadRef : context.headRef();

        String correctionPrUrl = "";
        if (!autoFixes.isEmpty() && hasText(targetBranch)) {
            correctionPrUrl =
                    openCorrectionPr(token, repo, context, targetBranch, autoFixes, humanReviews);
        }

        boolean commentUpdated = false;
        if (!humanReviews.isEmpty() || !correctionPrUrl.isBlank()) {
            try {
                String commentBody =
                        buildMarkerComment(summaryCommentBody, humanReviews, correctionPrUrl);
                upsertMarkerComment(originalPr, commentBody);
                commentUpdated = true;
            } catch (IOException | RuntimeException e) {
                throw new GitHubPublishException(correctionPrUrl, e);
            }
        }

        return new PublishResult(false, false, correctionPrUrl, commentUpdated, null);
    }

    private String openCorrectionPr(
            String token,
            GHRepository repo,
            GitEventContext context,
            String targetBranch,
            List<RepairDecision> autoFixes,
            List<RepairDecision> humanReviews)
            throws IOException {
        Map<String, String> filesToCommit = new LinkedHashMap<>();
        for (RepairDecision decision : autoFixes) {
            filesToCommit.put(decision.filePath(), decision.patchedFileContent());
        }

        if (filesToCommit.isEmpty()) {
            return "";
        }

        String baseSha =
                hasText(context.headSha())
                        ? context.headSha()
                        : repo.getBranch(targetBranch).getSHA1();
        String shortSha = baseSha.length() > 7 ? baseSha.substring(0, 7) : baseSha;
        String branchName =
                context.prNumber() != null
                        ? CORRECTION_BRANCH_PREFIX + "fix-pr-" + context.prNumber() + "-" + shortSha
                        : CORRECTION_BRANCH_PREFIX
                                + "fix-"
                                + StableIdFactory.contentHash(targetBranch)
                                + "-"
                                + shortSha;
        String targetLabel =
                context.prNumber() != null ? "PR #" + context.prNumber() : targetBranch;

        GHCommit headCommit = repo.getCommit(baseSha);
        String baseTreeSha = headCommit.getTree().getSha();
        GHTreeBuilder treeBuilder = repo.createTree().baseTree(baseTreeSha);
        for (Map.Entry<String, String> entry : filesToCommit.entrySet()) {
            treeBuilder.add(entry.getKey(), entry.getValue(), false);
        }
        GHTree tree = treeBuilder.create();
        if (baseTreeSha.equals(tree.getSha())) {
            LOGGER.info(
                    "Skipping correction PR for {} because patched content matches base tree {}",
                    targetLabel,
                    baseTreeSha);
            return "";
        }

        GHCommit commit =
                repo.createCommit()
                        .message(
                                CORRECTION_PR_TITLE_PREFIX
                                        + " apply "
                                        + autoFixes.size()
                                        + " verified doc fix(es) for "
                                        + targetLabel)
                        .tree(tree.getSha())
                        .parent(baseSha)
                        .create();

        String fullRef = "refs/heads/" + branchName;
        GHRef existingRef = findRef(repo, "heads/" + branchName);
        if (existingRef != null) {
            existingRef.updateTo(commit.getSHA1(), true);
        } else {
            repo.createRef(fullRef, commit.getSHA1());
        }

        String prTitle =
                CORRECTION_PR_TITLE_PREFIX + " update stale documentation for " + targetLabel;
        String prBody =
                buildCorrectionPrBody(context, targetBranch, shortSha, autoFixes, humanReviews);
        GHPullRequest existingPr = findOpenCorrectionPr(repo, branchName, targetBranch);
        GHPullRequest correctionPr =
                existingPr != null
                        ? existingPr
                        : repo.createPullRequest(prTitle, branchName, targetBranch, prBody);

        if (existingPr != null && context.prNumber() == null) {
            try {
                existingPr.setBody(prBody);
            } catch (IOException | RuntimeException e) {
                throw new GitHubPublishException(correctionPrUrl(existingPr), e);
            }
        }

        if (properties.isAutoMerge()) {
            try {
                autoMergeClient.enableAutoMerge(
                        token, correctionPr.getNodeId(), properties.getMergeMethod());
            } catch (IOException | RuntimeException e) {
                LOGGER.warn(
                        "Repository policy prevented auto-merge for {}: {}",
                        correctionPr.getHtmlUrl(),
                        e.getMessage());
            }
        }
        return correctionPrUrl(correctionPr);
    }

    private static String correctionPrUrl(GHPullRequest pr) {
        return pr.getHtmlUrl() != null ? pr.getHtmlUrl().toString() : "";
    }

    private static GHPullRequest findOpenCorrectionPr(
            GHRepository repo, String branchName, String baseRef) throws IOException {
        GHPullRequestQueryBuilder query = repo.queryPullRequests();
        if (query == null) {
            return null;
        }
        String owner = repo.getOwnerName();
        String headFilter =
                owner != null && !owner.isBlank() ? owner + ":" + branchName : branchName;
        var results = query.state(GHIssueState.OPEN).head(headFilter).base(baseRef).list();
        if (results == null) {
            return null;
        }
        for (GHPullRequest pr : results) {
            if (pr != null) {
                return pr;
            }
        }
        return null;
    }

    private static GHRef findRef(GHRepository repo, String refSuffix) {
        try {
            return repo.getRef(refSuffix);
        } catch (IOException e) {
            return null;
        }
    }

    private static void upsertMarkerComment(GHPullRequest pr, String body) throws IOException {
        for (GHIssueComment comment : pr.listComments()) {
            String existing = comment.getBody();
            if (existing != null && existing.contains(SELF_HEALING_DOCS_MARKER)) {
                comment.update(body);
                return;
            }
        }
        pr.comment(body);
    }

    private static String buildCorrectionPrBody(
            GitEventContext context,
            String targetBranch,
            String shortSha,
            List<RepairDecision> autoFixes,
            List<RepairDecision> humanReviews) {
        StringBuilder sb = new StringBuilder();
        sb.append("## Self-Healing Documentation Fixes\n\n");
        if (context.prNumber() != null) {
            sb.append("Targeted at PR #")
                    .append(context.prNumber())
                    .append(" branch `")
                    .append(targetBranch)
                    .append("`.\n\n");
        } else {
            sb.append("Targeted at branch `")
                    .append(targetBranch)
                    .append("` (commit `")
                    .append(shortSha)
                    .append("`).\n\n");
        }
        for (RepairDecision decision : autoFixes) {
            sb.append("- **Section:** `")
                    .append(decision.sectionId())
                    .append("` (`")
                    .append(decision.filePath())
                    .append("`)\n");
            sb.append("  - **Explanation:** ").append(decision.explanation()).append('\n');
            sb.append(
                    String.format(
                            Locale.ROOT,
                            "  - **Confidence:** %.2f (structuralValid=%s, validator=approved)\n",
                            decision.finalConfidence(),
                            decision.structuralValid()));
        }
        if (context.prNumber() == null && !humanReviews.isEmpty()) {
            sb.append("\n### Human Review Required\n\n");
            for (RepairDecision review : humanReviews) {
                sb.append("- `")
                        .append(review.sectionId())
                        .append("` (`")
                        .append(review.complexityReasons())
                        .append("`): ")
                        .append(review.explanation())
                        .append('\n');
            }
        }
        return sb.toString();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String buildMarkerComment(
            String summaryMarkdown, List<RepairDecision> humanReviews, String correctionPrUrl) {
        StringBuilder sb = new StringBuilder();
        sb.append(SELF_HEALING_DOCS_MARKER).append('\n');
        if (correctionPrUrl != null && !correctionPrUrl.isBlank()) {
            sb.append("### Auto-Fix Correction PR\n");
            sb.append("Opened correction PR: ").append(correctionPrUrl).append("\n\n");
        }
        if (!humanReviews.isEmpty()) {
            sb.append("### Human Review Required (`TODO` Drafts)\n\n");
            for (RepairDecision review : humanReviews) {
                sb.append("#### `").append(review.sectionId()).append("`\n");
                sb.append("- Reasons: `").append(review.complexityReasons()).append("`\n");
                sb.append(
                        String.format(
                                Locale.ROOT, "- Confidence: `%.2f`\n\n", review.finalConfidence()));
                sb.append("```markdown\n").append(review.todoCommentBlock()).append("\n```\n\n");
            }
        }
        if (summaryMarkdown != null && !summaryMarkdown.isBlank()) {
            sb.append(summaryMarkdown);
        }
        return sb.toString();
    }

    private String resolveRepositoryName(GitEventContext context) {
        String repo = envLookup.apply("GITHUB_REPOSITORY");
        if (repo != null && !repo.isBlank()) {
            return repo.trim();
        }
        return context.baseRepoFullName();
    }

    private String readPrTitleFromEvent() {
        String eventPath = envLookup.apply("GITHUB_EVENT_PATH");
        if (eventPath == null || eventPath.isBlank()) {
            return null;
        }
        Path path = Path.of(eventPath);
        if (!Files.isReadable(path)) {
            return null;
        }
        try {
            JsonNode root = jsonMapper.readTree(path.toFile());
            JsonNode title = root.path("pull_request").path("title");
            return title.isMissingNode() || title.isNull() ? null : title.asString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    static boolean isBotActor(String actor) {
        if (actor == null || actor.isBlank()) {
            return false;
        }
        String normalized = actor.trim().toLowerCase(Locale.ROOT);
        return normalized.endsWith("[bot]") || normalized.equals("github-actions");
    }

    static final class GraphQlAutoMergeClient implements AutoMergeClient {

        private static final URI GRAPHQL_URI = URI.create("https://api.github.com/graphql");
        private final HttpClient httpClient =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        private final JsonMapper jsonMapper;

        GraphQlAutoMergeClient(JsonMapper jsonMapper) {
            this.jsonMapper = jsonMapper;
        }

        @Override
        public void enableAutoMerge(String token, String pullRequestNodeId, MergeMethod mergeMethod)
                throws IOException {
            if (pullRequestNodeId == null || pullRequestNodeId.isBlank()) {
                throw new IOException("Pull request nodeId is missing");
            }
            String query =
                    "mutation($prId: ID!, $method: PullRequestMergeMethod!) { "
                            + "enablePullRequestAutoMerge(input: {pullRequestId: $prId, mergeMethod: $method}) { "
                            + "pullRequest { number } } }";
            Map<String, Object> payload =
                    Map.of(
                            "query",
                            query,
                            "variables",
                            Map.of("prId", pullRequestNodeId, "method", mergeMethod.name()));
            String body = jsonMapper.writeValueAsString(payload);
            HttpRequest request =
                    HttpRequest.newBuilder(GRAPHQL_URI)
                            .timeout(Duration.ofSeconds(15))
                            .header("Authorization", "Bearer " + token)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build();
            try {
                HttpResponse<String> response =
                        httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() >= 400) {
                    throw new IOException(
                            "GraphQL HTTP " + response.statusCode() + ": " + response.body());
                }
                JsonNode root = jsonMapper.readTree(response.body());
                if (root.has("errors") && !root.get("errors").isEmpty()) {
                    throw new IOException("GraphQL errors: " + root.get("errors"));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Auto-merge GraphQL call interrupted", e);
            }
        }
    }

    @SuppressWarnings("unused")
    private static Class<?> keepPatcherRef() {
        return SectionPatcher.class;
    }
}
