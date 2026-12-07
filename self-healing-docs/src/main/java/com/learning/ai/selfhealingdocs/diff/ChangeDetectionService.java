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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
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
        Map<String, ConfigContributions> touched = new LinkedHashMap<>();
        Map<String, List<ConfigPropertyEntry>> baseInputs = new TreeMap<>();
        Map<String, List<ConfigPropertyEntry>> headInputs = new TreeMap<>();

        for (ChangedFile file : snapshot.changedFiles()) {
            ChangedFile javaScoped =
                    scopeChangedFile(
                            file,
                            isAnalyzableJavaPath(file.oldPath()),
                            isAnalyzableJavaPath(file.newPath()));
            if (javaScoped != null) {
                detectJavaChanges(javaScoped, changes);
            }

            ChangedFile configScoped =
                    scopeChangedFile(
                            file,
                            isAnalyzableConfigPath(file.oldPath()),
                            isAnalyzableConfigPath(file.newPath()));
            if (configScoped == null) {
                continue;
            }

            boolean unchanged = configScoped.changeKind() == ChangeKind.UNCHANGED;
            boolean renamedWithinModule =
                    configScoped.renamed()
                            && RepoScanner.inferModule(configScoped.oldPath())
                                    .equals(RepoScanner.inferModule(configScoped.newPath()));
            addConfigContributions(
                    configScoped.oldPath(),
                    configScoped.baseContent(),
                    baseInputs,
                    touched,
                    true,
                    unchanged,
                    renamedWithinModule);
            addConfigContributions(
                    configScoped.newPath(),
                    configScoped.headContent(),
                    headInputs,
                    touched,
                    false,
                    unchanged,
                    renamedWithinModule);
        }

        if (!touched.isEmpty()) {
            snapshot.unchangedConfigBlobs()
                    .forEach((path, content) -> {
                        List<ConfigPropertyEntry> entries = extractFileConfigProps(path, content);
                        baseInputs.put(path, entries);
                        headInputs.put(path, entries);
                    });
            Map<String, ConfigPropertyEntry> mergedBaseById = mergeConfigInputs(baseInputs);
            Map<String, ConfigPropertyEntry> mergedHeadById = mergeConfigInputs(headInputs);
            touched.forEach((id, contribution) -> {
                ArtifactChange change =
                        contribution.compare(mergedBaseById.get(id), mergedHeadById.get(id));
                if (change != null) {
                    changes.add(change);
                }
            });
        }
        return changes;
    }

    private void addConfigContributions(
            String path,
            String content,
            Map<String, List<ConfigPropertyEntry>> inputs,
            Map<String, ConfigContributions> touched,
            boolean base,
            boolean unchanged,
            boolean renamedWithinModule) {
        List<ConfigPropertyEntry> entries = extractFileConfigProps(path, content);
        if (!entries.isEmpty()) {
            inputs.put(path, entries);
        }
        for (ConfigPropertyEntry entry : entries) {
            ConfigContributions contributions =
                    touched.computeIfAbsent(entry.id(), ignored -> new ConfigContributions());
            contributions.unchanged &= unchanged;
            contributions.renamed |= renamedWithinModule;
            Map<String, List<String>> excerpts = base ? contributions.base : contributions.head;
            List<String> snippets = excerpts.computeIfAbsent(path, ignored -> new ArrayList<>());
            entry.sources().stream()
                    .map(source -> sliceCode(content, source.span()))
                    .filter(snippet -> !snippet.isEmpty())
                    .distinct()
                    .forEach(snippets::add);
        }
    }

    private static Map<String, ConfigPropertyEntry> mergeConfigInputs(
            Map<String, List<ConfigPropertyEntry>> inputs) {
        return ConfigSchemaExtractor.mergeById(
                inputs.values().stream().flatMap(List::stream).toList());
    }

    private static final class ConfigContributions {
        private final Map<String, List<String>> base = new LinkedHashMap<>();
        private final Map<String, List<String>> head = new LinkedHashMap<>();
        private boolean unchanged = true;
        private boolean renamed;

        ArtifactChange compare(ConfigPropertyEntry before, ConfigPropertyEntry after) {
            ChangeKind kind;
            if (unchanged) {
                kind = ChangeKind.UNCHANGED;
            } else if (before == null) {
                kind = ChangeKind.ADDED;
            } else if (after == null) {
                kind = ChangeKind.REMOVED;
            } else if (Objects.equals(before.resolvedDefault(), after.resolvedDefault())
                    && Objects.equals(before.type(), after.type())) {
                if (!renamed) {
                    return null;
                }
                kind = ChangeKind.RENAMED;
            } else {
                kind = ChangeKind.MODIFIED;
            }
            ConfigPropertyEntry entry = after != null ? after : before;
            return new ArtifactChange(
                    entry.id(),
                    null,
                    ChangeType.CONFIGURATION,
                    kind,
                    entry.module(),
                    base.keySet().stream().findFirst().orElse(null),
                    head.keySet().stream().findFirst().orElse(null),
                    joinExcerpts(base),
                    joinExcerpts(head),
                    renamed,
                    null,
                    null,
                    before,
                    after);
        }

        private static String joinExcerpts(Map<String, List<String>> excerpts) {
            return String.join(
                    "\n\n",
                    excerpts.entrySet().stream()
                            .map(entry ->
                                    (excerpts.size() > 1 ? entry.getKey() + ":\n" : "")
                                            + String.join("\n", entry.getValue()))
                            .toList());
        }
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

    static boolean isAnalyzableConfigPath(String path) {
        return path != null
                && (RepoScanner.isConfigSourcePath(path)
                        || (!isIgnoredTestOrNonSource(path)
                                && (path.endsWith(".java") || isConfigResource(path))));
    }

    private List<ConfigPropertyEntry> extractFileConfigProps(String path, String content) {
        if (path == null || content == null) {
            return List.of();
        }
        String module = RepoScanner.inferModule(path);
        return configSchemaExtractor.extractSingleFile(module, path, content).properties();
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

        // A surviving handler may change conditions while another handler takes its old ID.
        Map<CodeArtifact, CodeArtifact> handlerMatches = new LinkedHashMap<>();
        for (CodeArtifact base : baseArtifacts) {
            if (base.kind() == ArtifactKind.ENDPOINT) {
                CodeArtifact head =
                        matchEndpointHandler(base, baseArtifacts, headArtifacts, unmatchedHeadById);
                if (head != null) {
                    handlerMatches.put(base, head);
                }
            }
        }

        for (CodeArtifact base : baseArtifacts) {
            CodeArtifact matchedHead = handlerMatches.get(base);
            boolean endpointIdChanged = matchedHead != null && !base.id().equals(matchedHead.id());
            if (matchedHead == null) {
                matchedHead = pollMatchingHead(base, unmatchedHeadById);
            }
            boolean inferredRename = false;
            if (matchedHead == null && file.renamed()) {
                matchedHead = findRenamedMatch(base, unmatchedHeadById);
                inferredRename = matchedHead != null;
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
                    !endpointIdChanged && isFunctionallyEqual(base, matchedHead);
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

    private static boolean isIgnoredTestOrNonSource(String path) {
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

    private static CodeArtifact matchEndpointHandler(
            CodeArtifact base,
            List<CodeArtifact> baseArtifacts,
            List<CodeArtifact> headArtifacts,
            Map<String, Deque<CodeArtifact>> unmatchedHeadById) {
        if (baseArtifacts.stream().filter(candidate -> sameEndpointHandler(base, candidate)).count()
                != 1) {
            return null;
        }
        List<CodeArtifact> candidates =
                headArtifacts.stream()
                        .filter(candidate -> sameEndpointHandler(base, candidate))
                        .toList();
        if (candidates.size() != 1) {
            return null;
        }
        return removeMatch(candidates.getFirst(), unmatchedHeadById);
    }

    private static CodeArtifact removeMatch(
            CodeArtifact candidate, Map<String, Deque<CodeArtifact>> unmatchedHeadById) {
        Deque<CodeArtifact> unmatched = unmatchedHeadById.get(candidate.id());
        if (unmatched == null || !unmatched.remove(candidate)) {
            return null;
        }
        if (unmatched.isEmpty()) {
            unmatchedHeadById.remove(candidate.id());
        }
        return candidate;
    }

    private static boolean sameEndpointHandler(CodeArtifact base, CodeArtifact candidate) {
        return candidate.kind() == ArtifactKind.ENDPOINT
                && base.module().equals(candidate.module())
                && Objects.equals(
                        base.metadata().get("ownerFqcn"), candidate.metadata().get("ownerFqcn"))
                && base.signature().equals(candidate.signature())
                && base.endpointPaths().equals(candidate.endpointPaths())
                && base.httpMethods().equals(candidate.httpMethods());
    }

    private static CodeArtifact findRenamedMatch(
            CodeArtifact base, Map<String, Deque<CodeArtifact>> unmatchedHeadById) {
        CodeArtifact match = null;
        for (Deque<CodeArtifact> group : unmatchedHeadById.values()) {
            for (CodeArtifact candidate : group) {
                if (candidate.kind() == base.kind()
                        && Objects.equals(candidate.name(), base.name())
                        && Objects.equals(candidate.signature(), base.signature())) {
                    if (match != null && base.kind() == ArtifactKind.ENDPOINT) {
                        return null;
                    }
                    if (match == null) {
                        match = candidate;
                    }
                }
            }
        }
        return match != null ? removeMatch(match, unmatchedHeadById) : null;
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
