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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
            Map<String, String> env = Map.of("GITHUB_EVENT_NAME", "workflow_dispatch");
            GitDiffService diffService = new GitDiffService(props, jsonMapper, env::get);

            GitDiffSnapshot snapshot = diffService.captureDiff(repoDir, Set.of(fileRel));
            assertThat(snapshot.eventContext().fullScan()).isTrue();
            List<ArtifactChange> changes = changeDetectionService.detectChanges(snapshot);
            assertThat(changes).isNotEmpty();
            assertThat(changes)
                    .allSatisfy(c -> {
                        assertThat(c.changeKind()).isEqualTo(ChangeKind.UNCHANGED);
                        assertThat(c.oldCode()).isEqualTo(c.newCode());
                    });
        }
    }
}
