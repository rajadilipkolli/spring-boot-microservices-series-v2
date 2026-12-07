/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.diff;

import com.learning.ai.selfhealingdocs.extract.CodeExtractor;
import com.learning.ai.selfhealingdocs.extract.ConfigSchemaExtractor;
import com.learning.ai.selfhealingdocs.extract.RepoScanner;
import com.learning.ai.selfhealingdocs.linking.StableIdFactory;
import com.learning.ai.selfhealingdocs.model.ArtifactChange;
import com.learning.ai.selfhealingdocs.model.ArtifactChange.ChangeType;
import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry.ConfigValueSource;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangedFile;
import com.learning.ai.selfhealingdocs.model.LineSpan;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
        return detectChanges(snapshot, List.of());
    }

    public List<ArtifactChange> detectChanges(
            GitDiffSnapshot snapshot, List<ConfigPropertyEntry> headRepoProperties) {
        List<ArtifactChange> changes = new ArrayList<>();
        List<ChangedFile> eligibleConfigFiles = new ArrayList<>();
        List<List<ConfigPropertyEntry>> perFileBaseProps = new ArrayList<>();
        List<List<ConfigPropertyEntry>> perFileHeadProps = new ArrayList<>();
        Set<String> changedPaths = new LinkedHashSet<>();

        for (ChangedFile file : snapshot.changedFiles()) {
            if (file.oldPath() != null) {
                changedPaths.add(normalizePath(file.oldPath()));
            }
            if (file.newPath() != null) {
                changedPaths.add(normalizePath(file.newPath()));
            }
            boolean baseJava = isAnalyzableJavaPath(file.oldPath());
            boolean headJava = isAnalyzableJavaPath(file.newPath());
            ChangedFile javaScoped = scopeChangedFile(file, baseJava, headJava);
            if (javaScoped != null) {
                detectJavaChanges(javaScoped, changes);
            }

            boolean baseConfig = isAnalyzableConfigPath(file.oldPath());
            boolean headConfig = isAnalyzableConfigPath(file.newPath());
            ChangedFile configScoped = scopeChangedFile(file, baseConfig, headConfig);
            if (configScoped != null) {
                eligibleConfigFiles.add(configScoped);
                perFileBaseProps.add(
                        extractFileConfigProps(configScoped.oldPath(), configScoped.baseContent()));
                perFileHeadProps.add(
                        extractFileConfigProps(configScoped.newPath(), configScoped.headContent()));
            }
        }

        if (eligibleConfigFiles.isEmpty()) {
            return changes;
        }

        List<ConfigPropertyEntry> unchangedRepoEntries =
                filterUnchangedRepoEntries(headRepoProperties, changedPaths);

        List<ConfigPropertyEntry> allBaseInputs = new ArrayList<>(unchangedRepoEntries);
        for (List<ConfigPropertyEntry> baseProps : perFileBaseProps) {
            allBaseInputs.addAll(baseProps);
        }
        List<ConfigPropertyEntry> allHeadInputs = new ArrayList<>(unchangedRepoEntries);
        for (List<ConfigPropertyEntry> headProps : perFileHeadProps) {
            allHeadInputs.addAll(headProps);
        }

        Map<String, ConfigPropertyEntry> mergedBaseById =
                ConfigSchemaExtractor.mergeById(allBaseInputs);
        Map<String, ConfigPropertyEntry> mergedHeadById =
                ConfigSchemaExtractor.mergeById(allHeadInputs);

        for (int i = 0; i < eligibleConfigFiles.size(); i++) {
            detectConfigChanges(
                    eligibleConfigFiles.get(i),
                    perFileBaseProps.get(i),
                    perFileHeadProps.get(i),
                    mergedBaseById,
                    mergedHeadById,
                    changes);
        }
        return changes;
    }

    private static ChangedFile scopeChangedFile(
            ChangedFile file, boolean baseInScope, boolean headInScope) {
        if (baseInScope && headInScope) {
            return file;
        }
        if (baseInScope) {
            return new ChangedFile(
                    file.oldPath(), null, ChangeKind.REMOVED, false, file.baseContent(), null);
        }
        if (headInScope) {
            return new ChangedFile(
                    null, file.newPath(), ChangeKind.ADDED, false, null, file.headContent());
        }
        return null;
    }

    private static boolean isAnalyzableJavaPath(String path) {
        return path != null && !isIgnoredTestOrNonSource(path) && path.endsWith(".java");
    }

    private static boolean isAnalyzableConfigPath(String path) {
        return path != null
                && !isIgnoredTestOrNonSource(path)
                && (path.endsWith(".java") || isConfigResource(path));
    }

    private List<ConfigPropertyEntry> extractFileConfigProps(String path, String content) {
        if (path == null || content == null) {
            return List.of();
        }
        String module = RepoScanner.inferModule(path);
        return configSchemaExtractor.extractSingleFile(module, path, content).properties();
    }

    private static List<ConfigPropertyEntry> filterUnchangedRepoEntries(
            List<ConfigPropertyEntry> headRepoProperties, Set<String> changedPaths) {
        if (headRepoProperties == null || headRepoProperties.isEmpty()) {
            return List.of();
        }
        List<ConfigPropertyEntry> unchanged = new ArrayList<>();
        for (ConfigPropertyEntry entry : headRepoProperties) {
            List<ConfigValueSource> keptSources =
                    entry.sources().stream()
                            .filter(s ->
                                    s.filePath() == null
                                            || !changedPaths.contains(normalizePath(s.filePath())))
                            .toList();
            if (!keptSources.isEmpty()) {
                unchanged.add(
                        new ConfigPropertyEntry(
                                entry.id(),
                                entry.module(),
                                entry.canonicalKey(),
                                entry.rawKey(),
                                entry.type(),
                                entry.resolvedDefault(),
                                keptSources,
                                entry.consumers(),
                                entry.span()));
            }
        }
        return unchanged;
    }

    private static String normalizePath(String path) {
        return path.replace('\\', '/');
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

        Map<String, Deque<CodeArtifact>> unmatchedHeadById = new LinkedHashMap<>();
        for (CodeArtifact head : headArtifacts) {
            unmatchedHeadById
                    .computeIfAbsent(head.id(), ignored -> new ArrayDeque<>())
                    .addLast(head);
        }

        for (CodeArtifact base : baseArtifacts) {
            CodeArtifact matchedHead = pollMatchingHead(base, unmatchedHeadById);
            boolean inferredRename = false;

            if (matchedHead == null && file.renamed()) {
                matchedHead = findRenamedMatch(base, unmatchedHeadById);
                if (matchedHead != null) {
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

            boolean functionallyEqual = isFunctionallyEqual(base, matchedHead);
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

        for (Deque<CodeArtifact> remaining : unmatchedHeadById.values()) {
            for (CodeArtifact added : remaining) {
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
    }

    private void detectConfigChanges(
            ChangedFile file,
            List<ConfigPropertyEntry> fileBaseProps,
            List<ConfigPropertyEntry> fileHeadProps,
            Map<String, ConfigPropertyEntry> mergedBaseById,
            Map<String, ConfigPropertyEntry> mergedHeadById,
            List<ArtifactChange> changes) {
        String oldPath = file.oldPath();
        String newPath = file.newPath();
        String oldModule = oldPath != null ? RepoScanner.inferModule(oldPath) : "root";
        String newModule = newPath != null ? RepoScanner.inferModule(newPath) : oldModule;

        if (file.changeKind() == ChangeKind.UNCHANGED) {
            for (ConfigPropertyEntry fileProp : fileHeadProps) {
                ConfigPropertyEntry resolvedProp =
                        mergedHeadById.getOrDefault(fileProp.id(), fileProp);
                String excerpt = sliceCode(file.headContent(), fileProp.span());
                changes.add(
                        new ArtifactChange(
                                resolvedProp.id(),
                                null,
                                ChangeType.CONFIGURATION,
                                ChangeKind.UNCHANGED,
                                resolvedProp.module(),
                                oldPath,
                                newPath,
                                excerpt,
                                excerpt,
                                false,
                                null,
                                null,
                                resolvedProp,
                                resolvedProp));
            }
            return;
        }

        Map<String, ConfigPropertyEntry> fileBaseByKey = new LinkedHashMap<>();
        for (ConfigPropertyEntry base : fileBaseProps) {
            fileBaseByKey.put(base.canonicalKey(), base);
        }
        Map<String, ConfigPropertyEntry> fileHeadByKey = new LinkedHashMap<>();
        for (ConfigPropertyEntry head : fileHeadProps) {
            fileHeadByKey.put(head.canonicalKey(), head);
        }

        Set<String> touchedKeys = new LinkedHashSet<>(fileBaseByKey.keySet());
        touchedKeys.addAll(fileHeadByKey.keySet());

        for (String canonicalKey : touchedKeys) {
            ConfigPropertyEntry fileBase = fileBaseByKey.get(canonicalKey);
            ConfigPropertyEntry fileHead = fileHeadByKey.get(canonicalKey);
            String baseId = StableIdFactory.configKeyId(oldModule, canonicalKey);
            String headId = StableIdFactory.configKeyId(newModule, canonicalKey);

            ConfigPropertyEntry resolvedBase = mergedBaseById.getOrDefault(baseId, fileBase);
            ConfigPropertyEntry resolvedHead = mergedHeadById.getOrDefault(headId, fileHead);

            String baseExcerpt =
                    fileBase != null ? sliceCode(file.baseContent(), fileBase.span()) : "";
            String headExcerpt =
                    fileHead != null ? sliceCode(file.headContent(), fileHead.span()) : "";

            if (resolvedHead == null) {
                if (resolvedBase != null) {
                    changes.add(
                            new ArtifactChange(
                                    resolvedBase.id(),
                                    null,
                                    ChangeType.CONFIGURATION,
                                    ChangeKind.REMOVED,
                                    resolvedBase.module(),
                                    oldPath,
                                    newPath,
                                    baseExcerpt,
                                    "",
                                    file.renamed(),
                                    null,
                                    null,
                                    resolvedBase,
                                    null));
                }
                continue;
            }

            if (resolvedBase == null) {
                changes.add(
                        new ArtifactChange(
                                resolvedHead.id(),
                                null,
                                ChangeType.CONFIGURATION,
                                ChangeKind.ADDED,
                                resolvedHead.module(),
                                oldPath,
                                newPath,
                                "",
                                headExcerpt,
                                false,
                                null,
                                null,
                                null,
                                resolvedHead));
                continue;
            }

            boolean sameDefault =
                    Objects.equals(resolvedBase.resolvedDefault(), resolvedHead.resolvedDefault());
            boolean sameType = Objects.equals(resolvedBase.type(), resolvedHead.type());
            if (sameDefault && sameType && !file.renamed()) {
                continue;
            }
            changes.add(
                    new ArtifactChange(
                            resolvedHead.id(),
                            !resolvedBase.id().equals(resolvedHead.id()) ? resolvedBase.id() : null,
                            ChangeType.CONFIGURATION,
                            file.renamed() && sameDefault
                                    ? ChangeKind.RENAMED
                                    : ChangeKind.MODIFIED,
                            resolvedHead.module(),
                            oldPath,
                            newPath,
                            baseExcerpt,
                            headExcerpt,
                            file.renamed(),
                            null,
                            null,
                            resolvedBase,
                            resolvedHead));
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

    private static boolean isFunctionallyEqual(CodeArtifact base, CodeArtifact head) {
        return Objects.equals(base.fingerprint(), head.fingerprint())
                && Objects.equals(base.endpointPaths(), head.endpointPaths())
                && Objects.equals(base.httpMethods(), head.httpMethods())
                && Objects.equals(base.securityAnnotations(), head.securityAnnotations())
                && Objects.equals(base.requestParameters(), head.requestParameters());
    }

    private static CodeArtifact pollMatchingHead(
            CodeArtifact base, Map<String, Deque<CodeArtifact>> unmatchedHeadById) {
        Deque<CodeArtifact> candidates = unmatchedHeadById.get(base.id());
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        CodeArtifact chosen = null;
        Iterator<CodeArtifact> it = candidates.iterator();
        while (it.hasNext()) {
            CodeArtifact candidate = it.next();
            if (isFunctionallyEqual(base, candidate)) {
                it.remove();
                chosen = candidate;
                break;
            }
        }
        if (chosen == null) {
            chosen = candidates.removeFirst();
        }
        if (candidates.isEmpty()) {
            unmatchedHeadById.remove(base.id());
        }
        return chosen;
    }

    private static CodeArtifact findRenamedMatch(
            CodeArtifact base, Map<String, Deque<CodeArtifact>> unmatchedHeadById) {
        Iterator<Map.Entry<String, Deque<CodeArtifact>>> mapIt =
                unmatchedHeadById.entrySet().iterator();
        while (mapIt.hasNext()) {
            Deque<CodeArtifact> group = mapIt.next().getValue();
            Iterator<CodeArtifact> it = group.iterator();
            while (it.hasNext()) {
                CodeArtifact candidate = it.next();
                if (candidate.kind() == base.kind()
                        && Objects.equals(candidate.name(), base.name())
                        && Objects.equals(candidate.signature(), base.signature())) {
                    it.remove();
                    if (group.isEmpty()) {
                        mapIt.remove();
                    }
                    return candidate;
                }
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
