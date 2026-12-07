/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.diff;

import com.learning.ai.selfhealingdocs.extract.CodeExtractor;
import com.learning.ai.selfhealingdocs.extract.ConfigSchemaExtractor;
import com.learning.ai.selfhealingdocs.extract.RepoScanner;
import com.learning.ai.selfhealingdocs.model.ArtifactChange;
import com.learning.ai.selfhealingdocs.model.ArtifactChange.ChangeType;
import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangedFile;
import com.learning.ai.selfhealingdocs.model.LineSpan;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Runs Phase 1 extractors on base and head blobs, filters test files and AST-identical
 * whitespace/comment/Javadoc edits, matches renames, and emits classified {@link ArtifactChange}s.
 */
@Service
public class ChangeDetectionService {

    private final CodeExtractor codeExtractor;
    private final ConfigSchemaExtractor configSchemaExtractor;

    public ChangeDetectionService(
            CodeExtractor codeExtractor, ConfigSchemaExtractor configSchemaExtractor) {
        this.codeExtractor = codeExtractor;
        this.configSchemaExtractor = configSchemaExtractor;
    }

    public List<ArtifactChange> detectChanges(GitDiffSnapshot snapshot) {
        List<ArtifactChange> changes = new ArrayList<>();

        for (ChangedFile file : snapshot.changedFiles()) {
            String effectivePath = file.newPath() != null ? file.newPath() : file.oldPath();
            if (effectivePath == null || isIgnoredTestOrNonSource(effectivePath)) {
                continue;
            }
            if (effectivePath.endsWith(".java")) {
                detectJavaChanges(file, changes);
                detectConfigChanges(file, changes);
            } else if (isConfigResource(effectivePath)) {
                detectConfigChanges(file, changes);
            }
        }
        return changes;
    }

    private void detectJavaChanges(ChangedFile file, List<ArtifactChange> changes) {
        String oldPath = file.oldPath();
        String newPath = file.newPath();
        String oldModule = oldPath != null ? RepoScanner.inferModule(oldPath) : "root";
        String newModule = newPath != null ? RepoScanner.inferModule(newPath) : oldModule;

        List<CodeArtifact> baseArtifacts =
                file.baseContent() != null
                        ? codeExtractor
                                .extractFile(oldModule, oldPath, file.baseContent())
                                .artifacts()
                        : List.of();
        List<CodeArtifact> headArtifacts =
                file.headContent() != null
                        ? codeExtractor
                                .extractFile(newModule, newPath, file.headContent())
                                .artifacts()
                        : List.of();

        if (file.changeKind() == ChangeKind.UNCHANGED) {
            for (CodeArtifact head : headArtifacts) {
                String excerpt = sliceCode(file.headContent(), head.span());
                changes.add(
                        new ArtifactChange(
                                head.id(),
                                null,
                                classifyArtifact(head),
                                ChangeKind.UNCHANGED,
                                head.module(),
                                oldPath,
                                newPath,
                                excerpt,
                                excerpt,
                                false,
                                head,
                                head,
                                null,
                                null));
            }
            return;
        }

        Map<String, CodeArtifact> headById = new LinkedHashMap<>();
        for (CodeArtifact head : headArtifacts) {
            headById.put(head.id(), head);
        }

        Map<String, CodeArtifact> unmatchedHead = new LinkedHashMap<>(headById);
        for (CodeArtifact base : baseArtifacts) {
            CodeArtifact matchedHead = unmatchedHead.remove(base.id());
            boolean inferredRename = false;

            if (matchedHead == null && file.renamed()) {
                matchedHead = findRenamedMatch(base, unmatchedHead);
                if (matchedHead != null) {
                    unmatchedHead.remove(matchedHead.id());
                    inferredRename = true;
                }
            }

            if (matchedHead == null) {
                changes.add(
                        new ArtifactChange(
                                base.id(),
                                null,
                                classifyArtifact(base),
                                ChangeKind.REMOVED,
                                base.module(),
                                oldPath,
                                newPath,
                                sliceCode(file.baseContent(), base.span()),
                                "",
                                file.renamed(),
                                base,
                                null,
                                null,
                                null));
                continue;
            }

            boolean functionallyEqual =
                    Objects.equals(base.fingerprint(), matchedHead.fingerprint())
                            && Objects.equals(base.endpointPaths(), matchedHead.endpointPaths())
                            && Objects.equals(base.httpMethods(), matchedHead.httpMethods())
                            && Objects.equals(
                                    base.securityAnnotations(), matchedHead.securityAnnotations())
                            && Objects.equals(
                                    base.requestParameters(), matchedHead.requestParameters());
            if (functionallyEqual && !inferredRename && !file.renamed()) {
                continue;
            }

            ChangeKind kind =
                    (inferredRename || file.renamed()) && functionallyEqual
                            ? ChangeKind.RENAMED
                            : ChangeKind.MODIFIED;
            changes.add(
                    new ArtifactChange(
                            matchedHead.id(),
                            inferredRename || !base.id().equals(matchedHead.id())
                                    ? base.id()
                                    : null,
                            classifyArtifact(matchedHead),
                            kind,
                            matchedHead.module(),
                            oldPath,
                            newPath,
                            sliceCode(file.baseContent(), base.span()),
                            sliceCode(file.headContent(), matchedHead.span()),
                            inferredRename || file.renamed(),
                            base,
                            matchedHead,
                            null,
                            null));
        }

        for (CodeArtifact added : unmatchedHead.values()) {
            changes.add(
                    new ArtifactChange(
                            added.id(),
                            null,
                            classifyArtifact(added),
                            ChangeKind.ADDED,
                            added.module(),
                            oldPath,
                            newPath,
                            "",
                            sliceCode(file.headContent(), added.span()),
                            false,
                            null,
                            added,
                            null,
                            null));
        }
    }

    private void detectConfigChanges(ChangedFile file, List<ArtifactChange> changes) {
        String oldPath = file.oldPath();
        String newPath = file.newPath();
        String oldModule = oldPath != null ? RepoScanner.inferModule(oldPath) : "root";
        String newModule = newPath != null ? RepoScanner.inferModule(newPath) : oldModule;

        List<ConfigPropertyEntry> baseProps =
                file.baseContent() != null
                        ? configSchemaExtractor
                                .extractSingleFile(oldModule, oldPath, file.baseContent())
                                .properties()
                        : List.of();
        List<ConfigPropertyEntry> headProps =
                file.headContent() != null
                        ? configSchemaExtractor
                                .extractSingleFile(newModule, newPath, file.headContent())
                                .properties()
                        : List.of();

        if (file.changeKind() == ChangeKind.UNCHANGED) {
            for (ConfigPropertyEntry prop : headProps) {
                String excerpt = sliceCode(file.headContent(), prop.span());
                changes.add(
                        new ArtifactChange(
                                prop.id(),
                                null,
                                ChangeType.CONFIGURATION,
                                ChangeKind.UNCHANGED,
                                prop.module(),
                                oldPath,
                                newPath,
                                excerpt,
                                excerpt,
                                false,
                                null,
                                null,
                                prop,
                                prop));
            }
            return;
        }

        Map<String, ConfigPropertyEntry> headByKey = new LinkedHashMap<>();
        for (ConfigPropertyEntry head : headProps) {
            headByKey.put(head.canonicalKey(), head);
        }

        for (ConfigPropertyEntry base : baseProps) {
            ConfigPropertyEntry head = headByKey.remove(base.canonicalKey());
            if (head == null) {
                changes.add(
                        new ArtifactChange(
                                base.id(),
                                null,
                                ChangeType.CONFIGURATION,
                                ChangeKind.REMOVED,
                                base.module(),
                                oldPath,
                                newPath,
                                sliceCode(file.baseContent(), base.span()),
                                "",
                                file.renamed(),
                                null,
                                null,
                                base,
                                null));
                continue;
            }
            boolean sameDefault = Objects.equals(base.resolvedDefault(), head.resolvedDefault());
            boolean sameType = Objects.equals(base.type(), head.type());
            if (sameDefault && sameType && !file.renamed()) {
                continue;
            }
            changes.add(
                    new ArtifactChange(
                            head.id(),
                            !base.id().equals(head.id()) ? base.id() : null,
                            ChangeType.CONFIGURATION,
                            file.renamed() && sameDefault
                                    ? ChangeKind.RENAMED
                                    : ChangeKind.MODIFIED,
                            head.module(),
                            oldPath,
                            newPath,
                            sliceCode(file.baseContent(), base.span()),
                            sliceCode(file.headContent(), head.span()),
                            file.renamed(),
                            null,
                            null,
                            base,
                            head));
        }

        for (ConfigPropertyEntry added : headByKey.values()) {
            changes.add(
                    new ArtifactChange(
                            added.id(),
                            null,
                            ChangeType.CONFIGURATION,
                            ChangeKind.ADDED,
                            added.module(),
                            oldPath,
                            newPath,
                            "",
                            sliceCode(file.headContent(), added.span()),
                            false,
                            null,
                            null,
                            null,
                            added));
        }
    }

    static ChangeType classifyArtifact(CodeArtifact artifact) {
        if (artifact.kind() == ArtifactKind.ENDPOINT
                || !artifact.endpointPaths().isEmpty()
                || !artifact.httpMethods().isEmpty()
                || !artifact.securityAnnotations().isEmpty()
                || !artifact.requestParameters().isEmpty()) {
            return ChangeType.API;
        }
        return ChangeType.FEATURE;
    }

    static boolean isIgnoredTestOrNonSource(String path) {
        String normalized = path.replace('\\', '/');
        if (normalized.contains("/src/test/") || normalized.startsWith("src/test/")) {
            return true;
        }
        String fileName = normalized.substring(normalized.lastIndexOf('/') + 1);
        return fileName.endsWith("Test.java")
                || fileName.endsWith("Tests.java")
                || fileName.endsWith("IntTest.java")
                || fileName.endsWith("IntegrationTest.java")
                || fileName.endsWith("IT.java");
    }

    private static boolean isConfigResource(String path) {
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        return fileName.startsWith("application")
                && (fileName.endsWith(".properties")
                        || fileName.endsWith(".yml")
                        || fileName.endsWith(".yaml"));
    }

    private static CodeArtifact findRenamedMatch(
            CodeArtifact base, Map<String, CodeArtifact> candidates) {
        for (CodeArtifact candidate : candidates.values()) {
            if (candidate.kind() == base.kind()
                    && Objects.equals(candidate.name(), base.name())
                    && Objects.equals(candidate.signature(), base.signature())) {
                return candidate;
            }
        }
        return null;
    }

    private static String sliceCode(String content, LineSpan span) {
        if (content == null || content.isEmpty() || span == null) {
            return "";
        }
        String[] lines = content.split("\\R", -1);
        int start = Math.max(0, span.startLine() - 1);
        int end = Math.min(lines.length, span.endLine());
        if (start >= end) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < end; i++) {
            if (i > start) {
                sb.append('\n');
            }
            sb.append(lines[i]);
        }
        return sb.toString();
    }
}
