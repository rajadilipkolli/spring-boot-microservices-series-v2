/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties.ScanMode;
import com.learning.ai.selfhealingdocs.diff.CandidateBuilder;
import com.learning.ai.selfhealingdocs.diff.ChangeDetectionService;
import com.learning.ai.selfhealingdocs.diff.GitDiffService;
import com.learning.ai.selfhealingdocs.extract.ConfigSchemaExtractor;
import com.learning.ai.selfhealingdocs.extract.JavaCodeExtractor;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher;
import com.learning.ai.selfhealingdocs.linking.ExactLinker;
import com.learning.ai.selfhealingdocs.linking.LinkingEngine;
import com.learning.ai.selfhealingdocs.linking.MappingStore;
import com.learning.ai.selfhealingdocs.linking.SemanticLinker;
import com.learning.ai.selfhealingdocs.markdown.MarkdownParser;
import com.learning.ai.selfhealingdocs.model.DeterministicMismatch.MismatchType;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;
import com.learning.ai.selfhealingdocs.patch.CorrectionGenerator;
import com.learning.ai.selfhealingdocs.patch.CorrectionValidator;
import com.learning.ai.selfhealingdocs.patch.RepairRouter;
import com.learning.ai.selfhealingdocs.patch.SectionPatcher;
import com.learning.ai.selfhealingdocs.patch.StructuralValidator;
import com.learning.ai.selfhealingdocs.report.SummaryWriter;
import com.learning.ai.selfhealingdocs.verify.StalenessVerifier;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.json.JsonMapper;

class PipelineServiceRemovedArtifactTest {

    @Test
    void shouldPreserveBaseLinksForRemovedMethodAndEndpointAndEmitMismatches(@TempDir Path tempDir)
            throws Exception {
        Path repoDir = tempDir.resolve("repo");
        Files.createDirectories(repoDir.resolve("catalog-service/src/main/java/com/example"));

        String baseSha;
        String headSha;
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
                        @GetMapping("/legacy")
                        public String legacyEndpoint() { return "legacy"; }

                        public String legacyHelper() { return "helper"; }

                        @GetMapping("/items")
                        public String items() { return "ok"; }
                    }
                    """);
            Files.writeString(
                    repoDir.resolve("catalog-service/README.md"),
                    """
                    # Catalog Service

                    ## Legacy API

                    Calls `/catalog-service/api/catalog/legacy` and `CatalogController#legacyHelper`.
                    """);
            git.add().addFilepattern(".").call();
            RevCommit base = git.commit().setMessage("base").call();
            baseSha = base.getName();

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
            git.add().addFilepattern(".").call();
            RevCommit head = git.commit().setMessage("head").call();
            headSha = head.getName();
        }

        SelfHealingProperties props = new SelfHealingProperties();
        props.setRepoRoot(repoDir.toString());
        props.setOutputDir(".self-healing-docs");
        props.setMode(ScanMode.PR);
        props.setBaseSha(baseSha);
        props.setHeadSha(headSha);
        props.setSemanticLinkingEnabled(false);

        var result = pipeline(props).runFullPipeline(false);

        assertThat(result.changes())
                .anyMatch(c ->
                        c.changeKind() == ChangeKind.REMOVED
                                && c.artifactId().contains("legacyHelper"))
                .anyMatch(c ->
                        c.changeKind() == ChangeKind.REMOVED
                                && c.artifactId().contains("/api/catalog/legacy"));

        assertThat(result.ranking().selected())
                .anySatisfy(cand ->
                        assertThat(cand.hardEvidence())
                                .anyMatch(m -> m.type() == MismatchType.REMOVED_SYMBOL))
                .anySatisfy(cand ->
                        assertThat(cand.hardEvidence())
                                .anyMatch(m -> m.type() == MismatchType.ENDPOINT_DRIFT));
    }

    @Test
    void shouldScanUnlinkedProductionConfigurationWithTestLikeName(@TempDir Path repoDir)
            throws Exception {
        Path config = repoDir.resolve("src/main/java/com/example/LoadTest.java");
        Files.createDirectories(config.getParent());
        Files.writeString(
                config,
                """
                package com.example;
                import org.springframework.boot.context.properties.ConfigurationProperties;
                @ConfigurationProperties("load")
                public class LoadTest {
                    private int workers = 3;
                }
                """);
        String commitSha;
        try (Git git = Git.init().setDirectory(repoDir.toFile()).call()) {
            git.add().addFilepattern(".").call();
            commitSha = git.commit().setMessage("add production configuration").call().getName();
        }

        SelfHealingProperties props = new SelfHealingProperties();
        props.setRepoRoot(repoDir.toString());
        props.setMode(ScanMode.FULL);
        props.setBaseSha(commitSha);
        props.setHeadSha(commitSha);
        props.setSemanticLinkingEnabled(false);

        var result = pipeline(props).runFullPipeline(false);

        assertThat(result.ranking().selected()).isEmpty();
        assertThat(result.changes())
                .singleElement()
                .satisfies(change -> {
                    assertThat(change.changeKind()).isEqualTo(ChangeKind.UNCHANGED);
                    assertThat(change.headConfig().rawKey()).isEqualTo("load.workers");
                    assertThat(change.headConfig().resolvedDefault()).isEqualTo("3");
                });
    }

    private static PipelineService pipeline(SelfHealingProperties props) {
        JsonMapper jsonMapper = JsonMapper.builder().build();
        JavaCodeExtractor codeExtractor = new JavaCodeExtractor();
        ConfigSchemaExtractor configExtractor = new ConfigSchemaExtractor();
        MarkdownParser markdownParser = new MarkdownParser();
        LinkingEngine linkingEngine =
                new LinkingEngine(new ExactLinker(), mock(SemanticLinker.class));
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        @SuppressWarnings("unchecked")
        ObjectProvider<ChatClient.Builder> emptyChatProvider = mock(ObjectProvider.class);

        return new PipelineService(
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
                mock(GitHubPublisher.class),
                new SummaryWriter(props));
    }
}
