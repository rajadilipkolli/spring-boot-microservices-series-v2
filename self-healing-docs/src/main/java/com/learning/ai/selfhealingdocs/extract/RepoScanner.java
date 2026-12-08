/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.extract;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Discovers repository modules, Java sources, configuration files, and Markdown documents. */
public class RepoScanner {

    private static final Set<String> IGNORED_DIRS =
            Set.of(
                    ".git",
                    ".idea",
                    ".mvn",
                    "target",
                    "build",
                    "node_modules",
                    ".self-healing-docs");

    public record RepoFiles(
            List<SourceFile> javaFiles,
            List<SourceFile> configFiles,
            List<SourceFile> markdownFiles) {}

    public record SourceFile(String module, String repoRelativePath, Path absolutePath) {}

    public RepoFiles scan(Path repoRoot) throws IOException {
        Path normalizedRoot = repoRoot.toAbsolutePath().normalize();
        List<SourceFile> javaFiles = new ArrayList<>();
        List<SourceFile> configFiles = new ArrayList<>();
        List<SourceFile> markdownFiles = new ArrayList<>();

        try (Stream<Path> walk = Files.walk(normalizedRoot)) {
            List<Path> files =
                    walk.filter(Files::isRegularFile)
                            .filter(path -> !isIgnored(normalizedRoot, path))
                            .sorted(Comparator.comparing(Path::toString))
                            .toList();

            for (Path file : files) {
                String rel = toUnixPath(normalizedRoot.relativize(file));
                String module = inferModule(rel);
                if (rel.endsWith(".java") && hasSourceDir(rel, "src/main/java/")) {
                    javaFiles.add(new SourceFile(module, rel, file));
                } else if (isConfigFile(rel)) {
                    configFiles.add(new SourceFile(module, rel, file));
                } else if (isMarkdownFile(rel)) {
                    markdownFiles.add(new SourceFile(module, rel, file));
                }
            }
        }
        return new RepoFiles(javaFiles, configFiles, markdownFiles);
    }

    public static String inferModule(String repoRelativePath) {
        String unix = toUnixPath(repoRelativePath);
        int slash = unix.indexOf('/');
        if (slash <= 0) {
            return "root";
        }
        String top = unix.substring(0, slash);
        if ("docs".equals(top)
                || "deployment".equals(top)
                || ".github".equals(top)
                || "src".equals(top)) {
            return "root";
        }
        return top;
    }

    private static boolean isIgnored(Path root, Path file) {
        Path rel = root.relativize(file);
        for (Path part : rel) {
            if (IGNORED_DIRS.contains(part.toString())) {
                return true;
            }
        }
        String unix = toUnixPath(rel);
        return hasSourceDir(unix, "src/test/");
    }

    public static boolean isConfigSourcePath(String path) {
        path = toUnixPath(path);
        if (hasSourceDir(path, "src/test/")) {
            return false;
        }
        for (String part : path.split("/")) {
            if (IGNORED_DIRS.contains(part)) {
                return false;
            }
        }
        return (path.endsWith(".java") && hasSourceDir(path, "src/main/java/"))
                || isConfigFile(path);
    }

    private static boolean isConfigFile(String rel) {
        if (!hasSourceDir(rel, "src/main/resources/")) {
            return false;
        }
        String fileName = rel.substring(rel.lastIndexOf('/') + 1);
        return (fileName.startsWith("application")
                && (fileName.endsWith(".properties")
                        || fileName.endsWith(".yml")
                        || fileName.endsWith(".yaml")));
    }

    private static boolean isMarkdownFile(String rel) {
        String lower = rel.toLowerCase();
        if (!lower.endsWith(".md")) {
            return false;
        }
        return !lower.startsWith(".ai/") && !lower.startsWith(".agents/");
    }

    private static boolean hasSourceDir(String unixPath, String sourceDir) {
        return unixPath.startsWith(sourceDir) || unixPath.contains("/" + sourceDir);
    }

    private static String toUnixPath(Path path) {
        return toUnixPath(path.toString());
    }

    private static String toUnixPath(String path) {
        return path.replace('\\', '/');
    }
}
