/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.diff;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties.ScanMode;
import com.learning.ai.selfhealingdocs.extract.RepoScanner;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangedFile;
import com.learning.ai.selfhealingdocs.model.GitEventContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.UserPrincipal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.CanceledException;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.diff.RenameDetector;
import org.eclipse.jgit.errors.ConfigInvalidException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.filter.RevFilter;
import org.eclipse.jgit.treewalk.AbstractTreeIterator;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.util.SystemReader;
import org.eclipse.jgit.util.io.DisabledOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Opens the workspace via JGit, resolves PR/workflow_dispatch context from {@code
 * GITHUB_EVENT_PATH} with explicit SHA overrides, detects renames, and reads full git blobs.
 */
@Service
public class GitDiffService {

    private static final Logger LOGGER = LoggerFactory.getLogger(GitDiffService.class);
    private static final Path GITHUB_WORKSPACE = Path.of("/github/workspace");

    private final SelfHealingProperties properties;
    private final JsonMapper jsonMapper;
    private final UnaryOperator<String> envLookup;

    @Autowired
    public GitDiffService(SelfHealingProperties properties, JsonMapper jsonMapper) {
        this(properties, jsonMapper, System::getenv);
    }

    GitDiffService(
            SelfHealingProperties properties,
            JsonMapper jsonMapper,
            UnaryOperator<String> envLookup) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.envLookup = envLookup;
    }

    public GitDiffSnapshot captureDiff(Path repoRoot, Set<String> fullScanPaths)
            throws IOException {
        Path normalizedRoot = repoRoot.toAbsolutePath().normalize();
        verifyContainerWorkspaceAccess(normalizedRoot);

        try (Git git = openWithSafeDirectory(normalizedRoot)) {
            Repository repository = git.getRepository();
            Comparison comparison = resolveComparison(repository);
            GitEventContext context = comparison.context();

            if (context.fullScan()) {
                return captureFullScan(repository, context, fullScanPaths);
            }
            return captureTreeDiff(repository, context, comparison.useMergeBase());
        }
    }

    private record Comparison(GitEventContext context, boolean useMergeBase) {}

    private Comparison resolveComparison(Repository repository) throws IOException {
        String eventName = envLookup.apply("GITHUB_EVENT_NAME");
        String eventPath = envLookup.apply("GITHUB_EVENT_PATH");
        String actor = envLookup.apply("GITHUB_ACTOR");

        String baseSha = null;
        String headSha = null;
        Integer prNumber = null;
        String headRef = null;
        String eventRef = null;
        String baseRef = null;
        String headRepo = null;
        String baseRepo = null;

        if (eventPath != null && !eventPath.isBlank()) {
            Path path = Path.of(eventPath);
            if (Files.isReadable(path)) {
                JsonNode root = jsonMapper.readTree(path.toFile());
                JsonNode pr = root.path("pull_request");
                if (!pr.isMissingNode() && !pr.isNull()) {
                    baseSha = nonBlankText(pr.path("base").path("sha"));
                    headSha = nonBlankText(pr.path("head").path("sha"));
                    if (pr.path("number").isInt()) {
                        prNumber = pr.path("number").asInt();
                    }
                    headRef = nonBlankText(pr.path("head").path("ref"));
                    baseRef = nonBlankText(pr.path("base").path("ref"));
                    headRepo = nonBlankText(pr.path("head").path("repo").path("full_name"));
                    baseRepo = nonBlankText(pr.path("base").path("repo").path("full_name"));
                }
                eventRef = nonBlankText(root.path("ref"));
                if (baseRepo == null || baseRepo.isBlank()) {
                    baseRepo = nonBlankText(root.path("repository").path("full_name"));
                }
                if (actor == null || actor.isBlank()) {
                    actor = nonBlankText(root.path("sender").path("login"));
                }
            }
        }
        boolean headTag = false;
        if (headRef == null) {
            String envRef = nonBlankText(envLookup.apply("GITHUB_REF"));
            String refName = nonBlankText(envLookup.apply("GITHUB_REF_NAME"));
            String selectedRef = eventRef;
            if (selectedRef == null) {
                // A qualified branch or tag carries more information than GITHUB_REF_NAME.
                selectedRef = isBranchOrTag(envRef) || refName == null ? envRef : refName;
            }
            if (isBranchOrTag(selectedRef)) {
                headTag = selectedRef.startsWith(Constants.R_TAGS);
                headRef =
                        selectedRef.substring(
                                headTag ? Constants.R_TAGS.length() : Constants.R_HEADS.length());
            } else {
                // Dispatch payloads and GITHUB_REF_NAME can carry only the short name.
                headTag =
                        isBranchOrTag(envRef)
                                ? envRef.startsWith(Constants.R_TAGS)
                                : "tag".equalsIgnoreCase(envLookup.apply("GITHUB_REF_TYPE"));
                headRef = selectedRef;
            }
        }
        if (headRef == null && !headTag) {
            String fullBranch = repository.getFullBranch();
            if (fullBranch != null && fullBranch.startsWith(Constants.R_HEADS)) {
                headRef = fullBranch.substring(Constants.R_HEADS.length());
            }
        }

        boolean eventHead = headSha != null;
        boolean configuredBase =
                properties.getBaseSha() != null && !properties.getBaseSha().isBlank();
        boolean configuredHead =
                properties.getHeadSha() != null && !properties.getHeadSha().isBlank();
        if (configuredBase) {
            baseSha = properties.getBaseSha().trim();
        }
        if (configuredHead) {
            headSha = properties.getHeadSha().trim();
        }
        if (properties.getPrNumber() != null) {
            prNumber = properties.getPrNumber();
        }

        boolean explicitDiffShas = baseSha != null && headSha != null && !baseSha.equals(headSha);
        boolean fullScan =
                properties.getMode() == ScanMode.FULL
                        || ("workflow_dispatch".equalsIgnoreCase(eventName) && !explicitDiffShas);

        if (headSha == null || headSha.isBlank()) {
            ObjectId resolvedHead = repository.resolve("HEAD");
            headSha = resolvedHead != null ? resolvedHead.getName() : "HEAD";
        }
        if (baseSha == null || baseSha.isBlank()) {
            if (fullScan) {
                baseSha = headSha;
            } else {
                ObjectId resolvedParent = repository.resolve(headSha + "^");
                baseSha = resolvedParent != null ? resolvedParent.getName() : headSha;
            }
        }

        boolean forkPr =
                headRepo != null && baseRepo != null && !headRepo.equalsIgnoreCase(baseRepo);

        return new Comparison(
                new GitEventContext(
                        baseSha, headSha, prNumber, fullScan, forkPr, actor, headRef, baseRef,
                        headRepo, baseRepo, headTag),
                eventHead && !(configuredBase && configuredHead));
    }

    private GitDiffSnapshot captureFullScan(
            Repository repository, GitEventContext context, Set<String> fullScanPaths)
            throws IOException {
        ObjectId headId = repository.resolve(context.headSha());
        if (headId == null) {
            throw new IOException("Unable to resolve head SHA: " + context.headSha());
        }

        List<ChangedFile> changedFiles = new ArrayList<>();
        Map<String, String> headMarkdownBlobs = new LinkedHashMap<>();
        Map<String, String> unchangedConfigBlobs;

        try (RevWalk revWalk = new RevWalk(repository);
                ObjectReader reader = repository.newObjectReader()) {
            RevCommit headCommit = revWalk.parseCommit(headId);
            Set<String> targetPaths = new LinkedHashSet<>(fullScanPaths);

            for (String path : targetPaths) {
                if (!isSupportedHeadPath(path)) {
                    continue;
                }
                String content = readBlob(repository, reader, headCommit, path);
                if (content == null) {
                    continue;
                }
                if (isMarkdownPath(path)) {
                    headMarkdownBlobs.put(path, content);
                } else {
                    changedFiles.add(
                            new ChangedFile(
                                    path, path, ChangeKind.UNCHANGED, false, content, content));
                }
            }
            unchangedConfigBlobs =
                    readUnchangedConfigBlobs(repository, reader, headCommit, changedFiles);
        }
        return new GitDiffSnapshot(
                context, changedFiles, Map.of(), headMarkdownBlobs, unchangedConfigBlobs);
    }

    private GitDiffSnapshot captureTreeDiff(
            Repository repository, GitEventContext context, boolean useMergeBase)
            throws IOException {
        ObjectId baseId = repository.resolve(context.baseSha());
        ObjectId headId = repository.resolve(context.headSha());
        if (baseId == null || headId == null) {
            throw new IOException(
                    "Unable to resolve SHAs base="
                            + context.baseSha()
                            + " head="
                            + context.headSha());
        }

        List<ChangedFile> changedFiles = new ArrayList<>();
        Map<String, String> renameMap = new LinkedHashMap<>();
        Map<String, String> headMarkdownBlobs = new LinkedHashMap<>();
        Map<String, String> unchangedConfigBlobs;

        try (RevWalk revWalk = new RevWalk(repository);
                ObjectReader reader = repository.newObjectReader();
                DiffFormatter diffFormatter = new DiffFormatter(DisabledOutputStream.INSTANCE)) {
            RevCommit baseCommit = revWalk.parseCommit(baseId);
            RevCommit headCommit = revWalk.parseCommit(headId);
            RevCommit diffBaseCommit =
                    useMergeBase
                            ? resolveMergeBase(repository, revWalk, baseCommit, headCommit)
                            : baseCommit;

            AbstractTreeIterator baseTree = prepareTreeParser(reader, diffBaseCommit);
            AbstractTreeIterator headTree = prepareTreeParser(reader, headCommit);

            diffFormatter.setRepository(repository);
            List<DiffEntry> rawEntries = diffFormatter.scan(baseTree, headTree);

            RenameDetector renameDetector = new RenameDetector(repository);
            renameDetector.setRenameScore(60);
            renameDetector.addAll(rawEntries);
            List<DiffEntry> entries;
            try {
                entries = renameDetector.compute(reader, null);
            } catch (CanceledException e) {
                throw new IOException("Rename detection canceled", e);
            }

            for (DiffEntry entry : entries) {
                if (isGitLinkEntry(entry)) {
                    continue;
                }
                String oldPath =
                        DiffEntry.DEV_NULL.equals(entry.getOldPath()) ? null : entry.getOldPath();
                String newPath =
                        DiffEntry.DEV_NULL.equals(entry.getNewPath()) ? null : entry.getNewPath();

                String baseContent =
                        oldPath != null && isSupportedBasePath(oldPath)
                                ? readBlob(repository, reader, diffBaseCommit, oldPath)
                                : null;
                String headContent =
                        newPath != null && isSupportedHeadPath(newPath)
                                ? readBlob(repository, reader, headCommit, newPath)
                                : null;

                boolean renamed =
                        entry.getChangeType() == DiffEntry.ChangeType.RENAME
                                || entry.getChangeType() == DiffEntry.ChangeType.COPY;
                if (renamed && oldPath != null && newPath != null) {
                    renameMap.put(oldPath, newPath);
                }

                ChangeKind kind = mapChangeKind(entry.getChangeType());
                changedFiles.add(
                        new ChangedFile(oldPath, newPath, kind, renamed, baseContent, headContent));

                if (newPath != null && isMarkdownPath(newPath) && headContent != null) {
                    headMarkdownBlobs.put(newPath, headContent);
                }
            }
            unchangedConfigBlobs =
                    readUnchangedConfigBlobs(repository, reader, headCommit, changedFiles);
        }
        return new GitDiffSnapshot(
                context, changedFiles, renameMap, headMarkdownBlobs, unchangedConfigBlobs);
    }

    private Git openWithSafeDirectory(Path repoRoot) throws IOException {
        try {
            return Git.open(repoRoot.toFile());
        } catch (IOException firstError) {
            if (isOwnershipRejection(firstError) || Files.exists(GITHUB_WORKSPACE)) {
                configureSafeDirectory(repoRoot);
                return Git.open(repoRoot.toFile());
            }
            throw firstError;
        }
    }

    private void verifyContainerWorkspaceAccess(Path repoRoot) {
        Path checkTarget = Files.exists(GITHUB_WORKSPACE) ? GITHUB_WORKSPACE : repoRoot;
        if (!Files.exists(checkTarget)) {
            return;
        }
        if (!Files.isReadable(checkTarget)) {
            LOGGER.warn("Workspace path is not readable: {}", checkTarget);
        }
        try {
            UserPrincipal owner = Files.getOwner(checkTarget);
            String currentUser = System.getProperty("user.name", "");
            if ("root".equals(currentUser) && owner != null && !owner.getName().contains("root")) {
                configureSafeDirectory(checkTarget);
            }
        } catch (IOException | UnsupportedOperationException e) {
            LOGGER.debug("Skipping owner check for {}: {}", checkTarget, e.getMessage());
        }
    }

    void configureSafeDirectory(Path directory) {
        try {
            StoredConfig userConfig = SystemReader.getInstance().getUserConfig();
            userConfig.load();
            List<String> existing =
                    new ArrayList<>(
                            Arrays.asList(userConfig.getStringList("safe", null, "directory")));
            String target = directory.toAbsolutePath().normalize().toString().replace('\\', '/');
            if (!existing.contains(target)) {
                existing.add(target);
                userConfig.setStringList("safe", null, "directory", existing);
                userConfig.save();
                LOGGER.info("Configured JGit safe.directory for {}", target);
            }
        } catch (IOException | ConfigInvalidException e) {
            LOGGER.warn("Failed to update JGit safe.directory config: {}", e.getMessage());
        }
    }

    private static boolean isOwnershipRejection(Throwable error) {
        String msg = error.getMessage();
        return msg != null
                && (msg.contains("dubious ownership")
                        || msg.contains("safe.directory")
                        || msg.contains("owner"));
    }

    private static AbstractTreeIterator prepareTreeParser(ObjectReader reader, RevCommit commit)
            throws IOException {
        CanonicalTreeParser parser = new CanonicalTreeParser();
        parser.reset(reader, commit.getTree().getId());
        return parser;
    }

    private static String readBlob(
            Repository repository, ObjectReader reader, RevCommit commit, String path)
            throws IOException {
        try (var tw = TreeWalk.forPath(repository, path, commit.getTree())) {
            if (tw == null) {
                return null;
            }
            FileMode mode = tw.getFileMode(0);
            if (FileMode.GITLINK.equals(mode) || mode.getObjectType() != Constants.OBJ_BLOB) {
                return null;
            }
            ObjectId blobId = tw.getObjectId(0);
            byte[] bytes = reader.open(blobId).getBytes();
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    private static boolean isGitLinkEntry(DiffEntry entry) {
        boolean oldGitLinkOrMissing =
                FileMode.GITLINK.equals(entry.getOldMode())
                        || FileMode.MISSING.equals(entry.getOldMode());
        boolean newGitLinkOrMissing =
                FileMode.GITLINK.equals(entry.getNewMode())
                        || FileMode.MISSING.equals(entry.getNewMode());
        return oldGitLinkOrMissing
                && newGitLinkOrMissing
                && (FileMode.GITLINK.equals(entry.getOldMode())
                        || FileMode.GITLINK.equals(entry.getNewMode()));
    }

    private static Map<String, String> readUnchangedConfigBlobs(
            Repository repository,
            ObjectReader reader,
            RevCommit headCommit,
            List<ChangedFile> files)
            throws IOException {
        Set<String> touchedPaths = new LinkedHashSet<>();
        Set<String> touchedModules = new LinkedHashSet<>();
        for (ChangedFile file : files) {
            addTouchedPath(file.oldPath(), touchedPaths, touchedModules);
            addTouchedPath(file.newPath(), touchedPaths, touchedModules);
        }
        if (touchedModules.isEmpty()) {
            return Map.of();
        }

        Map<String, String> blobs = new LinkedHashMap<>();
        try (TreeWalk tree = new TreeWalk(repository)) {
            tree.addTree(headCommit.getTree());
            tree.setRecursive(true);
            while (tree.next()) {
                String path = tree.getPathString();
                FileMode mode = tree.getFileMode(0);
                if (!touchedPaths.contains(path)
                        && touchedModules.contains(RepoScanner.inferModule(path))
                        && RepoScanner.isConfigSourcePath(path)
                        && (FileMode.REGULAR_FILE.equals(mode)
                                || FileMode.EXECUTABLE_FILE.equals(mode))) {
                    blobs.put(
                            path,
                            new String(
                                    reader.open(tree.getObjectId(0)).getBytes(),
                                    StandardCharsets.UTF_8));
                }
            }
        }
        return blobs;
    }

    private static void addTouchedPath(String path, Set<String> paths, Set<String> modules) {
        if (path != null) {
            paths.add(path);
            if (ChangeDetectionService.isAnalyzableConfigPath(path)) {
                modules.add(RepoScanner.inferModule(path));
            }
        }
    }

    private static RevCommit resolveMergeBase(
            Repository repository, RevWalk revWalk, RevCommit baseCommit, RevCommit headCommit)
            throws IOException {
        if (baseCommit.getId().equals(headCommit.getId())) {
            return baseCommit;
        }
        try (RevWalk mergeWalk = new RevWalk(repository)) {
            mergeWalk.setRevFilter(RevFilter.MERGE_BASE);
            mergeWalk.markStart(mergeWalk.parseCommit(baseCommit.getId()));
            mergeWalk.markStart(mergeWalk.parseCommit(headCommit.getId()));
            RevCommit mergeBase = mergeWalk.next();
            if (mergeBase == null) {
                LOGGER.warn(
                        "No merge base found between {} and {}; falling back to direct base",
                        baseCommit.getName(),
                        headCommit.getName());
                return baseCommit;
            }
            return revWalk.parseCommit(mergeBase.getId());
        }
    }

    private static boolean isSupportedBasePath(String path) {
        return isSupportedCodeOrConfigPath(path);
    }

    private static boolean isSupportedHeadPath(String path) {
        return isSupportedCodeOrConfigPath(path) || isMarkdownPath(path);
    }

    private static boolean isSupportedCodeOrConfigPath(String path) {
        String normalized = path.replace('\\', '/');
        if (normalized.endsWith(".java")) {
            return true;
        }
        String fileName = normalized.substring(normalized.lastIndexOf('/') + 1);
        return fileName.startsWith("application")
                && (fileName.endsWith(".properties")
                        || fileName.endsWith(".yml")
                        || fileName.endsWith(".yaml"));
    }

    private static boolean isMarkdownPath(String path) {
        return path.toLowerCase(Locale.ROOT).endsWith(".md");
    }

    private static ChangeKind mapChangeKind(DiffEntry.ChangeType type) {
        return switch (type) {
            case ADD, COPY -> ChangeKind.ADDED;
            case MODIFY -> ChangeKind.MODIFIED;
            case DELETE -> ChangeKind.REMOVED;
            case RENAME -> ChangeKind.RENAMED;
        };
    }

    private static String nonBlankText(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        return nonBlankText(node.asString());
    }

    private static String nonBlankText(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    private static boolean isBranchOrTag(String ref) {
        return ref != null
                && (ref.startsWith(Constants.R_HEADS) || ref.startsWith(Constants.R_TAGS));
    }
}
