/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.diff;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties.ScanMode;
import com.learning.ai.selfhealingdocs.extract.ConfigSchemaExtractor;
import com.learning.ai.selfhealingdocs.extract.JavaCodeExtractor;
import com.learning.ai.selfhealingdocs.model.ArtifactChange;
import com.learning.ai.selfhealingdocs.model.ArtifactChange.ChangeType;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangedFile;
import com.learning.ai.selfhealingdocs.model.GitEventContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheEditor;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

class GitDiffServiceAndChangeDetectionTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final ChangeDetectionService changeDetectionService =
            new ChangeDetectionService(new JavaCodeExtractor(), new ConfigSchemaExtractor());

    @Test
    void shouldDetectRenamesFilterNoiseAndTestsAndClassifyChanges(@TempDir Path tempDir)
            throws Exception {
        Path repoDir = tempDir.resolve("repo");
        Files.createDirectories(repoDir.resolve("catalog-service/src/main/java/com/example"));
        Files.createDirectories(repoDir.resolve("catalog-service/src/test/java/com/example"));
        Files.createDirectories(repoDir.resolve("catalog-service/src/main/resources"));

        try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
            Files.writeString(
                    repoDir.resolve(
                            "catalog-service/src/main/java/com/example/CatalogController.java"),
                    """
                    package com.example;
                    import org.springframework.web.bind.annotation.GetMapping;
                    import org.springframework.web.bind.annotation.RequestMapping;
                    import org.springframework.web.bind.annotation.RestController;
                    @RestController
                    @RequestMapping("/api/catalog")
                    public class CatalogController {
                        @GetMapping("/items")
                        public String items() { return "ok"; }
                    }
                    """);
            Files.writeString(
                    repoDir.resolve(
                            "catalog-service/src/main/java/com/example/FormattingOnly.java"),
                    """
                    package com.example;
                    public class FormattingOnly {
                        /** Base javadoc */
                        public int value() { return 1; }
                    }
                    """);
            Files.writeString(
                    repoDir.resolve("catalog-service/src/main/java/com/example/LegacyHelper.java"),
                    """
                    package com.example;
                    public class LegacyHelper {
                        public String help() { return "help"; }
                    }
                    """);
            Files.writeString(
                    repoDir.resolve("catalog-service/src/main/resources/application.yml"),
                    "catalog:\n  page-size: 20\n");

            git.add().addFilepattern(".").call();
            RevCommit baseCommit = git.commit().setMessage("base").call();

            // 1. Modify endpoint (API)
            Files.writeString(
                    repoDir.resolve(
                            "catalog-service/src/main/java/com/example/CatalogController.java"),
                    """
                    package com.example;
                    import org.springframework.web.bind.annotation.GetMapping;
                    import org.springframework.web.bind.annotation.RequestMapping;
                    import org.springframework.web.bind.annotation.RestController;
                    @RestController
                    @RequestMapping("/api/v2/catalog")
                    public class CatalogController {
                        @GetMapping("/items")
                        public String items() { return "ok"; }
                    }
                    """);
            // 2. Whitespace/comment/Javadoc only edit -> must be filtered out
            Files.writeString(
                    repoDir.resolve(
                            "catalog-service/src/main/java/com/example/FormattingOnly.java"),
                    """
                    package com.example;
                    public class FormattingOnly {
                        /** Changed javadoc comment */
                        // added comment
                        public int value() {
                            return 1;
                        }
                    }
                    """);
            // 3. Rename LegacyHelper.java -> ModernHelper.java (large enough content for rename
            // detection)
            Files.delete(
                    repoDir.resolve("catalog-service/src/main/java/com/example/LegacyHelper.java"));
            Files.writeString(
                    repoDir.resolve("catalog-service/src/main/java/com/example/ModernHelper.java"),
                    """
                    package com.example;
                    public class ModernHelper {
                        public String help() { return "help"; }
                    }
                    """);
            // 4. Modify configuration default
            Files.writeString(
                    repoDir.resolve("catalog-service/src/main/resources/application.yml"),
                    "catalog:\n  page-size: 50\n");
            // 5. Add test file -> must be ignored
            Files.writeString(
                    repoDir.resolve(
                            "catalog-service/src/test/java/com/example/CatalogControllerTest.java"),
                    "package com.example; class CatalogControllerTest {}");

            git.add().addFilepattern(".").call();
            git.rm()
                    .addFilepattern("catalog-service/src/main/java/com/example/LegacyHelper.java")
                    .call();
            RevCommit headCommit = git.commit().setMessage("head").call();

            Path eventFile = tempDir.resolve("event.json");
            Files.writeString(
                    eventFile,
                    """
                    {
                      "pull_request": {
                        "number": 42,
                        "base": {"sha": "%s", "ref": "main", "repo": {"full_name": "owner/repo"}},
                        "head": {"sha": "%s", "ref": "feat/update", "repo": {"full_name": "owner/repo"}}
                      },
                      "sender": {"login": "developer"}
                    }
                    """
                            .formatted(baseCommit.getName(), headCommit.getName()));

            SelfHealingProperties props = new SelfHealingProperties();
            props.setMode(ScanMode.PR);
            Map<String, String> env =
                    Map.of(
                            "GITHUB_EVENT_PATH",
                            eventFile.toString(),
                            "GITHUB_EVENT_NAME",
                            "pull_request");
            GitDiffService diffService = new GitDiffService(props, jsonMapper, env::get);

            GitDiffSnapshot snapshot = diffService.captureDiff(repoDir, Set.of());
            assertThat(snapshot.eventContext().prNumber()).isEqualTo(42);
            assertThat(snapshot.eventContext().forkPr()).isFalse();

            List<ArtifactChange> changes = changeDetectionService.detectChanges(snapshot);

            assertThat(changes)
                    .anyMatch(c ->
                            c.changeType() == ChangeType.API
                                    && c.artifactId().contains("/api/v2/catalog/items"));
            assertThat(changes)
                    .anyMatch(c ->
                            c.changeType() == ChangeType.CONFIGURATION
                                    && c.artifactId().contains("catalog.pagesize"));
            assertThat(changes).noneMatch(c -> c.artifactId().contains("FormattingOnly"));
            assertThat(changes).noneMatch(c -> c.artifactId().contains("CatalogControllerTest"));
        }
    }

    @Test
    void shouldEmitIdenticalOldAndNewCodeInFullWorkflowDispatchScan(@TempDir Path tempDir)
            throws Exception {
        Path repoDir = tempDir.resolve("repo");
        Files.createDirectories(repoDir.resolve("svc/src/main/java/com/example"));
        try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
            String fileRel = "svc/src/main/java/com/example/HelloController.java";
            Files.writeString(
                    repoDir.resolve(fileRel),
                    """
                    package com.example;
                    import org.springframework.web.bind.annotation.GetMapping;
                    import org.springframework.web.bind.annotation.RestController;
                    @RestController
                    public class HelloController {
                        @GetMapping("/hello")
                        public String hello() { return "world"; }
                    }
                    """);
            git.add().addFilepattern(".").call();
            git.commit().setMessage("init").call();

            SelfHealingProperties props = new SelfHealingProperties();
            props.setMode(ScanMode.FULL);
            Path eventFile = tempDir.resolve("workflow-dispatch-event.json");
            Files.writeString(
                    eventFile,
                    """
                    {
                      "ref": "refs/heads/main",
                      "repository": {"full_name": "owner/repo"},
                      "sender": {"login": "developer"}
                    }
                    """);
            Map<String, String> env =
                    Map.of(
                            "GITHUB_EVENT_NAME",
                            "workflow_dispatch",
                            "GITHUB_EVENT_PATH",
                            eventFile.toString());
            GitDiffService diffService = new GitDiffService(props, jsonMapper, env::get);

            GitDiffSnapshot snapshot = diffService.captureDiff(repoDir, Set.of(fileRel));
            assertThat(snapshot.eventContext().fullScan()).isTrue();
            assertThat(snapshot.eventContext().headRef()).isEqualTo("main");
            assertThat(snapshot.eventContext().baseRepoFullName()).isEqualTo("owner/repo");
            List<ArtifactChange> changes = changeDetectionService.detectChanges(snapshot);
            assertThat(changes).isNotEmpty();
            assertThat(changes)
                    .allSatisfy(c -> {
                        assertThat(c.changeKind()).isEqualTo(ChangeKind.UNCHANGED);
                        assertThat(c.oldCode()).isEqualTo(c.newCode());
                    });
        }
    }

    @ParameterizedTest
    @CsvSource({
        "refs/tags/release/v1, , , , true, release/v1",
        "release/v1, refs/tags/release/v1, release/v1, , true, release/v1",
        ", refs/tags/release/v1, release/v1, , true, release/v1",
        ", refs/tags/release/v1, , , true, release/v1",
        ", , release/v1, tag, true, release/v1",
        "refs/heads/release/v1, , , , false, release/v1",
        ", refs/heads/release/v1, release/v1, branch, false, release/v1",
        ", , release/v1, branch, false, release/v1",
        "refs/heads/refs/tags/release/v1, , , , false, refs/tags/release/v1"
    })
    void shouldPreserveDispatchRefType(
            String eventRef,
            String fullRef,
            String refName,
            String refType,
            boolean tag,
            String expectedRef,
            @TempDir Path tempDir)
            throws Exception {
        Path repoDir = Files.createDirectory(tempDir.resolve("repo"));
        try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
            git.commit().setAllowEmpty(true).setMessage("init").call();
            Map<String, String> env = new HashMap<>();
            env.put("GITHUB_EVENT_NAME", "workflow_dispatch");
            env.put("GITHUB_REF", fullRef);
            env.put("GITHUB_REF_NAME", refName);
            env.put("GITHUB_REF_TYPE", refType);
            if (eventRef != null) {
                Path event = tempDir.resolve("dispatch.json");
                Files.writeString(event, jsonMapper.writeValueAsString(Map.of("ref", eventRef)));
                env.put("GITHUB_EVENT_PATH", event.toString());
            }

            GitDiffService diffService =
                    new GitDiffService(new SelfHealingProperties(), jsonMapper, env::get);
            GitEventContext context = diffService.captureDiff(repoDir, Set.of()).eventContext();
            assertThat(context.headTag()).isEqualTo(tag);
            assertThat(context.headRef()).isEqualTo(expectedRef);
        }
    }

    @Test
    void shouldPreserveAllArtifactsEvenWhenMappingConditionsDifferOrIdsCollide() {
        String baseJava =
                """
                package com.example;
                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.RestController;
                @RestController
                public class DualController {
                    @GetMapping(value = "/items", params = "v=1")
                    public String itemsV1() { return "v1"; }
                }
                """;
        String headJava =
                """
                package com.example;
                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.RestController;
                @RestController
                public class DualController {
                    @GetMapping(value = "/items", params = "v=1")
                    public String itemsV1() { return "v1"; }

                    @GetMapping(value = "/items", params = "v=2")
                    public String itemsV2() { return "v2"; }

                    @GetMapping("/dup")
                    public String dupOne() { return "1"; }

                    @GetMapping("/dup")
                    public String dupTwo() { return "2"; }
                }
                """;

        ChangedFile changedFile =
                new ChangedFile(
                        "svc/src/main/java/com/example/DualController.java",
                        "svc/src/main/java/com/example/DualController.java",
                        ChangeKind.MODIFIED,
                        false,
                        baseJava,
                        headJava);
        GitDiffSnapshot snapshot =
                new GitDiffSnapshot(
                        new GitEventContext(
                                "base",
                                "head",
                                1,
                                false,
                                false,
                                "actor",
                                "feat",
                                "main",
                                "owner/repo",
                                "owner/repo"),
                        List.of(changedFile),
                        Map.of(),
                        Map.of());

        List<ArtifactChange> changes = changeDetectionService.detectChanges(snapshot);

        assertThat(changes)
                .filteredOn(c -> c.changeKind() == ChangeKind.ADDED)
                .extracting(c -> c.headArtifact().name())
                .containsExactlyInAnyOrder("itemsV2", "dupOne", "dupTwo");
    }

    @Test
    void shouldSkipGitLinkSubmoduleEntriesAndProcessRegularBlobs(@TempDir Path tempDir)
            throws Exception {
        Path repoDir = tempDir.resolve("repo-submodule");
        String appRel = "svc/src/main/java/com/example/App.java";
        Files.createDirectories(repoDir.resolve(appRel).getParent());

        try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
            Files.writeString(
                    repoDir.resolve(appRel),
                    "package com.example;\npublic class App { public int v() { return 1; } }\n");
            git.add().addFilepattern(".").call();
            RevCommit baseCommit = git.commit().setMessage("base").call();

            Files.writeString(
                    repoDir.resolve(appRel),
                    "package com.example;\npublic class App { public int v() { return 2; } }\n");
            git.add().addFilepattern(appRel).call();

            var repo = git.getRepository();
            DirCache dirCache = repo.lockDirCache();
            DirCacheEditor editor = dirCache.editor();
            editor.add(
                    new DirCacheEditor.PathEdit("libs/submod") {
                        @Override
                        public void apply(DirCacheEntry ent) {
                            ent.setFileMode(FileMode.GITLINK);
                            ent.setObjectId(
                                    ObjectId.fromString(
                                            "0123456789abcdef0123456789abcdef01234567"));
                        }
                    });
            editor.commit();

            ObjectId headCommitId;
            try (ObjectInserter inserter = repo.newObjectInserter()) {
                ObjectId treeId = dirCache.writeTree(inserter);
                PersonIdent ident = new PersonIdent("Test", "test@example.com");
                CommitBuilder commitBuilder = new CommitBuilder();
                commitBuilder.setTreeId(treeId);
                commitBuilder.setParentId(baseCommit.getId());
                commitBuilder.setAuthor(ident);
                commitBuilder.setCommitter(ident);
                commitBuilder.setMessage("update app and add submodule");
                headCommitId = inserter.insert(commitBuilder);
                inserter.flush();
            }
            RefUpdate refUpdate = repo.updateRef("HEAD");
            refUpdate.setNewObjectId(headCommitId);
            refUpdate.forceUpdate();

            SelfHealingProperties props = new SelfHealingProperties();
            props.setBaseSha(baseCommit.getName());
            props.setHeadSha(headCommitId.getName());
            GitDiffService diffService = new GitDiffService(props, jsonMapper, ignored -> null);

            GitDiffSnapshot diffSnapshot = diffService.captureDiff(repoDir, Set.of());
            assertThat(diffSnapshot.changedFiles())
                    .extracting(ChangedFile::newPath)
                    .containsExactly(appRel);
            assertThat(diffSnapshot.changedFiles().getFirst().headContent()).contains("return 2;");

            SelfHealingProperties fullProps = new SelfHealingProperties();
            fullProps.setMode(ScanMode.FULL);
            fullProps.setHeadSha(headCommitId.getName());
            GitDiffService fullDiffService =
                    new GitDiffService(fullProps, jsonMapper, ignored -> null);

            GitDiffSnapshot fullSnapshot =
                    fullDiffService.captureDiff(repoDir, Set.of("libs/submod", appRel));
            assertThat(fullSnapshot.changedFiles())
                    .extracting(ChangedFile::newPath)
                    .containsExactly(appRel);
        }
    }

    @Test
    void shouldConfigureSafeDirectoryOnlyForTargetWorkspaceWithoutWildcard(@TempDir Path tempDir)
            throws Exception {
        Path workspace = tempDir.resolve("workspace/repo");
        Files.createDirectories(workspace);
        FileBasedConfig tempUserConfig =
                new FileBasedConfig(tempDir.resolve("gitconfig").toFile(), FS.DETECTED);

        SystemReader original = SystemReader.getInstance();
        SystemReader.setInstance(
                new SystemReader() {
                    @Override
                    public String getHostname() {
                        return original.getHostname();
                    }

                    @Override
                    public String getenv(String variable) {
                        return original.getenv(variable);
                    }

                    @Override
                    public String getProperty(String key) {
                        return original.getProperty(key);
                    }

                    @Override
                    public FileBasedConfig openUserConfig(Config parent, FS fs) {
                        return tempUserConfig;
                    }

                    @Override
                    public FileBasedConfig openSystemConfig(Config parent, FS fs) {
                        return original.openSystemConfig(parent, fs);
                    }

                    @Override
                    public FileBasedConfig openJGitConfig(Config parent, FS fs) {
                        return original.openJGitConfig(parent, fs);
                    }

                    @Override
                    public StoredConfig getUserConfig() {
                        return tempUserConfig;
                    }

                    @Override
                    public long getCurrentTime() {
                        return original.getCurrentTime();
                    }

                    @Override
                    public int getTimezone(long when) {
                        return original.getTimezone(when);
                    }
                });
        try {
            GitDiffService diffService =
                    new GitDiffService(new SelfHealingProperties(), jsonMapper, ignored -> null);
            diffService.configureSafeDirectory(workspace);

            tempUserConfig.load();
            String expectedTarget =
                    workspace.toAbsolutePath().normalize().toString().replace('\\', '/');
            assertThat(tempUserConfig.getStringList("safe", null, "directory"))
                    .containsExactly(expectedTarget)
                    .doesNotContain("*");
        } finally {
            SystemReader.setInstance(original);
        }
    }

    @Test
    void shouldSkipBlobLoadingForUnsupportedFilesWhileRetainingMetadata(@TempDir Path tempDir)
            throws Exception {
        Path repoDir = tempDir.resolve("repo-unsupported");
        String appRel = "svc/src/main/java/com/example/App.java";
        String pngRel = "assets/diagram.png";
        String mdRel = "svc/README.md";
        Files.createDirectories(repoDir.resolve(appRel).getParent());
        Files.createDirectories(repoDir.resolve(pngRel).getParent());

        try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
            Files.writeString(
                    repoDir.resolve(appRel),
                    "package com.example;\npublic class App { public int v() { return 1; } }\n");
            Files.write(repoDir.resolve(pngRel), new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x00});
            Files.writeString(repoDir.resolve(mdRel), "# Old Title\n");
            git.add().addFilepattern(".").call();
            RevCommit baseCommit = git.commit().setMessage("base").call();

            Files.writeString(
                    repoDir.resolve(appRel),
                    "package com.example;\npublic class App { public int v() { return 2; } }\n");
            Files.write(repoDir.resolve(pngRel), new byte[] {(byte) 0xFF, (byte) 0xFE, 0x00, 0x01});
            Files.writeString(repoDir.resolve(mdRel), "# New Title\n");
            git.add().addFilepattern(".").call();
            RevCommit headCommit = git.commit().setMessage("head").call();

            SelfHealingProperties props = new SelfHealingProperties();
            props.setBaseSha(baseCommit.getName());
            props.setHeadSha(headCommit.getName());
            GitDiffService diffService = new GitDiffService(props, jsonMapper, ignored -> null);

            GitDiffSnapshot snapshot = diffService.captureDiff(repoDir, Set.of());

            ChangedFile pngEntry =
                    snapshot.changedFiles().stream()
                            .filter(f -> pngRel.equals(f.newPath()))
                            .findFirst()
                            .orElseThrow();
            assertThat(pngEntry.changeKind()).isEqualTo(ChangeKind.MODIFIED);
            assertThat(pngEntry.baseContent()).isNull();
            assertThat(pngEntry.headContent()).isNull();

            ChangedFile mdEntry =
                    snapshot.changedFiles().stream()
                            .filter(f -> mdRel.equals(f.newPath()))
                            .findFirst()
                            .orElseThrow();
            assertThat(mdEntry.baseContent()).isNull();
            assertThat(mdEntry.headContent()).isEqualTo("# New Title\n");
            assertThat(snapshot.headMarkdownBlobs()).containsEntry(mdRel, "# New Title\n");

            List<ArtifactChange> detected = changeDetectionService.detectChanges(snapshot);
            assertThat(detected).anySatisfy(c -> assertThat(c.newPath()).isEqualTo(appRel));
        }
    }

    @Test
    void shouldUseMergeBaseForEventDrivenPrAndDirectComparisonWhenBothShasExplicit(
            @TempDir Path tempDir) throws Exception {
        Path repoDir = tempDir.resolve("repo-merge-base");
        String prRel = "svc/src/main/java/com/example/PrController.java";
        String mainOnlyRel = "svc/src/main/java/com/example/MainOnlyController.java";
        Files.createDirectories(repoDir.resolve(prRel).getParent());

        try (Git git = Git.init().setInitialBranch("main").setDirectory(repoDir.toFile()).call()) {
            Files.writeString(
                    repoDir.resolve(prRel),
                    "package com.example;\npublic class PrController { public int v() { return 1; } }\n");
            git.add().addFilepattern(".").call();
            RevCommit ancestor = git.commit().setMessage("common ancestor").call();

            git.checkout().setCreateBranch(true).setName("feat/pr").setStartPoint(ancestor).call();
            Files.writeString(
                    repoDir.resolve(prRel),
                    "package com.example;\npublic class PrController { public int v() { return 2; } }\n");
            git.add().addFilepattern(".").call();
            RevCommit prHead = git.commit().setMessage("pr commit").call();

            git.checkout().setName("main").call();
            Files.writeString(
                    repoDir.resolve(mainOnlyRel),
                    "package com.example;\npublic class MainOnlyController { public int m() { return 1; } }\n");
            git.add().addFilepattern(".").call();
            RevCommit mainTip = git.commit().setMessage("main advance").call();

            Path eventFile = tempDir.resolve("pr-event.json");
            Files.writeString(
                    eventFile,
                    """
                    {
                      "pull_request": {
                        "number": 99,
                        "base": {"sha": "%s", "ref": "main", "repo": {"full_name": "owner/repo"}},
                        "head": {"sha": "%s", "ref": "feat/pr", "repo": {"full_name": "owner/repo"}}
                      }
                    }
                    """
                            .formatted(mainTip.getName(), prHead.getName()));

            // Event-driven comparison uses merge-base (ancestor -> prHead): excludes
            // MainOnlyController
            SelfHealingProperties eventProps = new SelfHealingProperties();
            eventProps.setMode(ScanMode.PR);
            GitDiffService eventDiffService =
                    new GitDiffService(
                            eventProps,
                            jsonMapper,
                            key ->
                                    switch (key) {
                                        case "GITHUB_EVENT_PATH" -> eventFile.toString();
                                        case "GITHUB_EVENT_NAME" -> "pull_request";
                                        default -> null;
                                    });

            GitDiffSnapshot mergeBaseSnapshot = eventDiffService.captureDiff(repoDir, Set.of());
            assertThat(mergeBaseSnapshot.changedFiles())
                    .extracting(ChangedFile::newPath)
                    .containsExactly(prRel);

            // Explicit comparison with both SHAs preserves direct base -> head diff
            SelfHealingProperties explicitProps = new SelfHealingProperties();
            explicitProps.setMode(ScanMode.PR);
            explicitProps.setBaseSha(mainTip.getName());
            explicitProps.setHeadSha(prHead.getName());
            GitDiffService explicitDiffService =
                    new GitDiffService(explicitProps, jsonMapper, ignored -> null);

            GitDiffSnapshot directSnapshot = explicitDiffService.captureDiff(repoDir, Set.of());
            assertThat(directSnapshot.changedFiles())
                    .extracting(f -> f.newPath() != null ? f.newPath() : f.oldPath())
                    .containsExactlyInAnyOrder(prRel, mainOnlyRel);

            git.checkout().setName("feat/pr").call();
            explicitProps.setHeadSha(null);
            GitDiffSnapshot localHeadSnapshot = explicitDiffService.captureDiff(repoDir, Set.of());
            assertThat(localHeadSnapshot.changedFiles())
                    .anyMatch(file ->
                            mainOnlyRel.equals(file.oldPath())
                                    && file.changeKind() == ChangeKind.REMOVED);
        }
    }

    @Test
    void shouldDistinguishEventHeadFromSyntheticMergeCheckoutWithBaseOnlyMarkdownEdit(
            @TempDir Path tempDir) throws Exception {
        Path repoDir = tempDir.resolve("repo-synthetic-merge");
        Files.createDirectories(repoDir.resolve("svc/src/main/java/com/example"));
        String prCodeRel = "svc/src/main/java/com/example/PrFeature.java";
        String baseDocRel = "svc/README.md";

        try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
            Files.writeString(
                    repoDir.resolve(baseDocRel),
                    "# Service\n\n## Overview\n\nOriginal base docs.\n");
            git.add().addFilepattern(".").call();
            RevCommit ancestor = git.commit().setMessage("ancestor").call();
            String baseBranch = git.getRepository().getBranch();

            git.checkout().setCreateBranch(true).setName("feat/pr-head").call();
            Files.createDirectories(repoDir.resolve(prCodeRel).getParent());
            Files.writeString(
                    repoDir.resolve(prCodeRel),
                    "package com.example; public class PrFeature { public void run() {} }");
            git.add().addFilepattern(".").call();
            RevCommit prHead = git.commit().setMessage("pr feature").call();

            git.checkout().setName(baseBranch).call();
            Files.writeString(
                    repoDir.resolve(baseDocRel),
                    "# Service\n\n## Overview\n\nBase-only Markdown edit on main.\n");
            git.add().addFilepattern(".").call();
            RevCommit baseTip = git.commit().setMessage("base-only doc edit").call();

            // Simulate GitHub Actions refs/pull/<n>/merge synthetic checkout
            git.checkout()
                    .setCreateBranch(true)
                    .setName("refs-pull-merge")
                    .setStartPoint(baseTip)
                    .call();
            Files.createDirectories(repoDir.resolve(prCodeRel).getParent());
            Files.writeString(
                    repoDir.resolve(prCodeRel),
                    "package com.example; public class PrFeature { public void run() {} }");
            git.add().addFilepattern(".").call();
            RevCommit syntheticMergeHead = git.commit().setMessage("synthetic merge").call();

            assertThat(syntheticMergeHead.getName()).isNotEqualTo(prHead.getName());
            assertThat(ancestor.getName()).isNotEqualTo(baseTip.getName());

            Path eventFile = tempDir.resolve("pr-event.json");
            Files.writeString(
                    eventFile,
                    """
                    {
                      "pull_request": {
                        "number": 77,
                        "base": {"sha": "%s", "ref": "master", "repo": {"full_name": "owner/repo"}},
                        "head": {"sha": "%s", "ref": "feat/pr-head", "repo": {"full_name": "owner/repo"}}
                      },
                      "sender": {"login": "developer"}
                    }
                    """
                            .formatted(baseTip.getName(), prHead.getName()));

            SelfHealingProperties props = new SelfHealingProperties();
            props.setMode(ScanMode.PR);
            Map<String, String> env =
                    Map.of(
                            "GITHUB_EVENT_PATH",
                            eventFile.toString(),
                            "GITHUB_EVENT_NAME",
                            "pull_request");
            GitDiffService diffService = new GitDiffService(props, jsonMapper, env::get);

            GitDiffSnapshot snapshot = diffService.captureDiff(repoDir, Set.of());
            assertThat(snapshot.eventContext().headSha()).isEqualTo(prHead.getName());
            assertThat(snapshot.changedFiles())
                    .extracting(ChangedFile::newPath)
                    .containsExactly(prCodeRel);
            assertThat(snapshot.headMarkdownBlobs()).doesNotContainKey(baseDocRel);
        }
    }

    @Test
    void shouldResolveConfigDefaultsAcrossAllModuleSourcesWhileRetainingChangedExcerpt(
            @TempDir Path tempDir) throws Exception {
        Path repoDir = tempDir.resolve("repo-config-merge");
        String propsJavaRel = "demo-service/src/main/java/com/example/LoadTest.java";
        String appYmlRel = "demo-service/src/main/resources/application.yml";
        Files.createDirectories(repoDir.resolve(propsJavaRel).getParent());
        Files.createDirectories(repoDir.resolve(appYmlRel).getParent());

        try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
            Files.writeString(
                    repoDir.resolve(propsJavaRel),
                    """
                    package com.example;
                    import org.springframework.boot.context.properties.ConfigurationProperties;
                    @ConfigurationProperties("demo")
                    public class LoadTest {
                        private int retryAttempts = 3;
                    }
                    """);
            Files.writeString(
                    repoDir.resolve(appYmlRel),
                    """
                    demo:
                      retry-attempts: 5
                    """);
            git.add().addFilepattern(".").call();
            RevCommit baseCommit = git.commit().setMessage("base").call();

            // 1. Change code default 3 -> 10 while application.yml (unchanged) still overrides to 5
            Files.writeString(
                    repoDir.resolve(propsJavaRel),
                    """
                    package com.example;
                    import org.springframework.boot.context.properties.ConfigurationProperties;
                    @ConfigurationProperties("demo")
                    public class LoadTest {
                        private int retryAttempts = 10;
                    }
                    """);
            git.add().addFilepattern(".").call();
            RevCommit codeOnlyCommit = git.commit().setMessage("code default edit").call();

            SelfHealingProperties props1 = new SelfHealingProperties();
            props1.setMode(ScanMode.PR);
            props1.setBaseSha(baseCommit.getName());
            props1.setHeadSha(codeOnlyCommit.getName());
            GitDiffSnapshot codeOnlySnapshot =
                    new GitDiffService(props1, jsonMapper, ignored -> null)
                            .captureDiff(repoDir, Set.of());
            List<ArtifactChange> codeOnlyChanges =
                    changeDetectionService.detectChanges(codeOnlySnapshot);
            assertThat(codeOnlyChanges).noneMatch(c -> c.changeType() == ChangeType.CONFIGURATION);

            // 2. Remove override in application.yml: effective default falls back from 5 to 10
            Files.writeString(repoDir.resolve(appYmlRel), "server:\n  port: 8080\n");
            git.add().addFilepattern(".").call();
            RevCommit ymlRemovedCommit = git.commit().setMessage("remove yml override").call();

            SelfHealingProperties props2 = new SelfHealingProperties();
            props2.setMode(ScanMode.PR);
            props2.setBaseSha(codeOnlyCommit.getName());
            props2.setHeadSha(ymlRemovedCommit.getName());
            // The worktree need not match the selected head.
            Files.writeString(
                    repoDir.resolve(propsJavaRel),
                    Files.readString(repoDir.resolve(propsJavaRel)).replace("= 10", "= 99"));
            GitDiffSnapshot ymlRemovedSnapshot =
                    new GitDiffService(props2, jsonMapper, ignored -> null)
                            .captureDiff(repoDir, Set.of());
            List<ArtifactChange> ymlRemovedChanges =
                    changeDetectionService.detectChanges(ymlRemovedSnapshot);
            ArtifactChange retryChange =
                    ymlRemovedChanges.stream()
                            .filter(c -> c.artifactId().contains("demo.retryattempts"))
                            .findFirst()
                            .orElseThrow();
            assertThat(retryChange.changeKind()).isEqualTo(ChangeKind.MODIFIED);
            assertThat(retryChange.baseConfig().resolvedDefault()).isEqualTo("5");
            assertThat(retryChange.headConfig().resolvedDefault()).isEqualTo("10");
            assertThat(retryChange.oldCode()).contains("retry-attempts: 5");
            assertThat(retryChange.newCode()).isEmpty();
        }
    }

    @Test
    void shouldResolveBothModuleDefaultsWhenAnOverrideMoves(@TempDir Path repoDir)
            throws Exception {
        String configPath = "/src/main/resources/application.properties";
        String javaPath = "/src/main/java/RetryProperties.java";
        String javaSource =
                """
                @ConfigurationProperties("demo")
                public class RetryProperties {
                    private int retryAttempts = %d;
                }
                """;
        try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
            for (String module : List.of("source", "destination")) {
                Files.createDirectories(repoDir.resolve(module + javaPath).getParent());
                Files.createDirectories(repoDir.resolve(module + configPath).getParent());
                Files.writeString(
                        repoDir.resolve(module + javaPath),
                        javaSource.formatted(module.equals("source") ? 3 : 10));
            }
            Files.writeString(repoDir.resolve("source" + configPath), "demo.retry-attempts=5\n");
            git.add().addFilepattern(".").call();
            RevCommit base = git.commit().setMessage("base").call();

            Files.move(
                    repoDir.resolve("source" + configPath),
                    repoDir.resolve("destination" + configPath));
            git.rm().addFilepattern("source" + configPath).call();
            git.add().addFilepattern("destination" + configPath).call();
            RevCommit head = git.commit().setMessage("move override").call();

            SelfHealingProperties props = new SelfHealingProperties();
            props.setMode(ScanMode.PR);
            props.setBaseSha(base.getName());
            props.setHeadSha(head.getName());
            GitDiffSnapshot snapshot =
                    new GitDiffService(props, jsonMapper, ignored -> null)
                            .captureDiff(repoDir, Set.of());
            assertThat(snapshot.renameMap())
                    .containsEntry("source" + configPath, "destination" + configPath);
            List<ArtifactChange> changes = changeDetectionService.detectChanges(snapshot);
            assertThat(changes)
                    .extracting(ArtifactChange::module)
                    .containsExactlyInAnyOrder("source", "destination");
            assertThat(changes)
                    .allSatisfy(change -> {
                        assertThat(change.changeKind()).isEqualTo(ChangeKind.MODIFIED);
                        assertThat(change.baseConfig().module()).isEqualTo(change.module());
                        assertThat(change.headConfig().module()).isEqualTo(change.module());
                        if (change.module().equals("source")) {
                            assertThat(change.baseConfig().resolvedDefault()).isEqualTo("5");
                            assertThat(change.headConfig().resolvedDefault()).isEqualTo("3");
                        } else {
                            assertThat(change.module()).isEqualTo("destination");
                            assertThat(change.baseConfig().resolvedDefault()).isEqualTo("10");
                            assertThat(change.headConfig().resolvedDefault()).isEqualTo("5");
                        }
                    });
        }
    }

    @Test
    void shouldCompareAKeyOnceAndKeepExcerptsFromAllChangedSources() {
        String javaPath = "svc/src/main/java/RetryProperties.java";
        String configPath = "svc/src/main/resources/application.properties";
        String javaSource =
                """
                @ConfigurationProperties("demo")
                public class RetryProperties {
                    private int retryAttempts = %d;
                }
                """;
        GitDiffSnapshot snapshot =
                new GitDiffSnapshot(
                        null,
                        List.of(
                                new ChangedFile(
                                        javaPath,
                                        javaPath,
                                        ChangeKind.MODIFIED,
                                        false,
                                        javaSource.formatted(3),
                                        javaSource.formatted(4)),
                                new ChangedFile(
                                        configPath,
                                        configPath,
                                        ChangeKind.MODIFIED,
                                        false,
                                        "demo.retry-attempts=5",
                                        "demo.retry-attempts=6")),
                        Map.of(),
                        Map.of());
        assertThat(changeDetectionService.detectChanges(snapshot))
                .filteredOn(change -> change.changeType() == ChangeType.CONFIGURATION)
                .singleElement()
                .satisfies(change -> {
                    assertThat(change.baseConfig().resolvedDefault()).isEqualTo("5");
                    assertThat(change.headConfig().resolvedDefault()).isEqualTo("6");
                    assertThat(change.oldCode())
                            .contains("retryAttempts = 3", "demo.retry-attempts=5");
                    assertThat(change.newCode())
                            .contains("retryAttempts = 4", "demo.retry-attempts=6");
                });
    }

    @Test
    void shouldMatchOnlyTheSurvivingEndpointWhenMappingConditionsChange() {
        String path = "svc/src/main/java/OrderController.java";
        String base =
                """
                @RestController
                public class OrderController {
                    @GetMapping(value = "/items", params = "v=1")
                    public String find() { return "items"; }
                    @GetMapping(value = "/items", params = "v=2")
                    public String legacy() { return "legacy"; }
                }
                """;
        String head =
                base.replace("v=1", "v=3")
                        .replace("v=2", "v=1")
                        .replace("legacy()", "replacement()");
        GitDiffSnapshot snapshot =
                new GitDiffSnapshot(
                        null,
                        List.of(
                                new ChangedFile(
                                        path, path, ChangeKind.MODIFIED, false, base, head)),
                        Map.of(),
                        Map.of());

        List<ArtifactChange> changes =
                changeDetectionService.detectChanges(snapshot).stream()
                        .filter(change -> change.changeType() == ChangeType.API)
                        .toList();
        assertThat(changes).hasSize(3);
        assertThat(changes)
                .filteredOn(change ->
                        change.baseArtifact() != null
                                && "find".equals(change.baseArtifact().name()))
                .singleElement()
                .satisfies(change -> {
                    assertThat(change.changeKind()).isEqualTo(ChangeKind.MODIFIED);
                    assertThat(change.renamedFromId()).isEqualTo(change.baseArtifact().id());
                    assertThat(change.artifactId()).isNotEqualTo(change.renamedFromId());
                    assertThat(change.oldCode()).contains("v=1");
                    assertThat(change.newCode()).contains("v=3");
                });
        assertThat(changes)
                .anyMatch(change ->
                        change.changeKind() == ChangeKind.REMOVED
                                && "legacy".equals(change.baseArtifact().name()));
        assertThat(changes)
                .anyMatch(change ->
                        change.changeKind() == ChangeKind.ADDED
                                && "replacement".equals(change.headArtifact().name()));
    }

    @Test
    void shouldTreatMovesAcrossScopeBoundariesAsRemovalsOrAdditions() {
        ChangedFile movedToTest =
                new ChangedFile(
                        "svc/src/main/java/com/example/OldHelper.java",
                        "svc/src/test/java/com/example/OldHelperTest.java",
                        ChangeKind.RENAMED,
                        true,
                        "package com.example;\npublic class OldHelper { public String run() { return \"ok\"; } }\n",
                        "package com.example;\nclass OldHelperTest { void t() {} }\n");
        ChangedFile movedFromTest =
                new ChangedFile(
                        "svc/src/test/java/com/example/NewServiceTest.java",
                        "svc/src/main/java/com/example/NewService.java",
                        ChangeKind.RENAMED,
                        true,
                        "package com.example;\nclass NewServiceTest { void oldTest() {} }\n",
                        "package com.example;\npublic class NewService { public String serve() { return \"ok\"; } }\n");

        GitDiffSnapshot snapshot =
                new GitDiffSnapshot(
                        new GitEventContext(
                                "base",
                                "head",
                                1,
                                false,
                                false,
                                "actor",
                                "feat",
                                "main",
                                "owner/repo",
                                "owner/repo"),
                        List.of(movedToTest, movedFromTest),
                        Map.of(
                                movedToTest.oldPath(),
                                movedToTest.newPath(),
                                movedFromTest.oldPath(),
                                movedFromTest.newPath()),
                        Map.of());

        List<ArtifactChange> changes = changeDetectionService.detectChanges(snapshot);

        assertThat(changes)
                .filteredOn(c -> c.artifactId().contains("OldHelper"))
                .isNotEmpty()
                .allSatisfy(c -> assertThat(c.changeKind()).isEqualTo(ChangeKind.REMOVED));
        assertThat(changes)
                .filteredOn(c -> c.artifactId().contains("NewService"))
                .isNotEmpty()
                .allSatisfy(c -> assertThat(c.changeKind()).isEqualTo(ChangeKind.ADDED));
        assertThat(changes)
                .noneMatch(c -> c.artifactId().contains("OldHelperTest"))
                .noneMatch(c -> c.artifactId().contains("NewServiceTest"));
    }
}
