/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.extract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RepoScannerTest {

    private final RepoScanner scanner = new RepoScanner();

    @Test
    void shouldScanRootRelativeAndModulePrefixedSourcesAndResources(@TempDir Path tempDir)
            throws IOException {
        Path rootJava = tempDir.resolve("src/main/java/com/example/App.java");
        Path rootRes = tempDir.resolve("src/main/resources/application.yml");
        Path rootTestJava = tempDir.resolve("src/test/java/com/example/AppTest.java");
        Path rootTestRes = tempDir.resolve("src/test/resources/application.yml");
        Path modJava =
                tempDir.resolve("order-service/src/main/java/com/example/OrderController.java");
        Path modRes = tempDir.resolve("order-service/src/main/resources/application.properties");
        Path modTestJava =
                tempDir.resolve("order-service/src/test/java/com/example/OrderTest.java");

        for (Path p :
                new Path[] {
                    rootJava, rootRes, rootTestJava, rootTestRes, modJava, modRes, modTestJava
                }) {
            Files.createDirectories(p.getParent());
            Files.writeString(p, "// fixture");
        }

        RepoScanner.RepoFiles result = scanner.scan(tempDir);

        assertThat(result.javaFiles())
                .extracting(
                        RepoScanner.SourceFile::module, RepoScanner.SourceFile::repoRelativePath)
                .containsExactlyInAnyOrder(
                        tuple("root", "src/main/java/com/example/App.java"),
                        tuple(
                                "order-service",
                                "order-service/src/main/java/com/example/OrderController.java"));

        assertThat(result.configFiles())
                .extracting(
                        RepoScanner.SourceFile::module, RepoScanner.SourceFile::repoRelativePath)
                .containsExactlyInAnyOrder(
                        tuple("root", "src/main/resources/application.yml"),
                        tuple(
                                "order-service",
                                "order-service/src/main/resources/application.properties"));
    }

    @Test
    void shouldInferRootForRootLevelSrcAndPreserveModulePrefix() {
        assertThat(RepoScanner.inferModule("src/main/java/com/example/App.java")).isEqualTo("root");
        assertThat(RepoScanner.inferModule("src/main/resources/application.yml")).isEqualTo("root");
        assertThat(RepoScanner.inferModule("README.md")).isEqualTo("root");
        assertThat(RepoScanner.inferModule("order-service/src/main/java/Order.java"))
                .isEqualTo("order-service");
        assertThat(RepoScanner.inferModule("order-service/src/main/resources/application.yml"))
                .isEqualTo("order-service");
    }
}
