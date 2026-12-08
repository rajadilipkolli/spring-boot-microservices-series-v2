/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.linking;

import com.learning.ai.selfhealingdocs.extract.RepoScanner;
import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry;
import com.learning.ai.selfhealingdocs.model.DocumentLink;
import com.learning.ai.selfhealingdocs.model.DocumentLink.LinkMatchType;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import com.learning.ai.selfhealingdocs.model.MarkdownSection.MarkdownReference;
import com.learning.ai.selfhealingdocs.model.MarkdownSection.ReferenceType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Performs module-scoped deterministic linking between extracted code/config artifacts and Markdown
 * sections before falling back to semantic embeddings.
 */
@Component
public class ExactLinker {

    public List<DocumentLink> link(
            List<CodeArtifact> artifacts,
            List<ConfigPropertyEntry> configProperties,
            List<MarkdownSection> sections) {
        Map<String, Set<String>> evidenceByPair = new LinkedHashMap<>();

        for (MarkdownSection section : sections) {
            String docModule = inferDocModule(section.filePath());

            for (CodeArtifact artifact : artifacts) {
                if (!moduleMatches(artifact.module(), docModule)) {
                    continue;
                }
                List<String> matches = matchArtifact(artifact, section);
                if (!matches.isEmpty()) {
                    String key = artifact.id() + "||" + section.id();
                    evidenceByPair
                            .computeIfAbsent(key, ignored -> new LinkedHashSet<>())
                            .addAll(matches);
                }
            }

            for (ConfigPropertyEntry config : configProperties) {
                if (!moduleMatches(config.module(), docModule)) {
                    continue;
                }
                List<String> matches = matchConfig(config, section);
                if (!matches.isEmpty()) {
                    String key = config.id() + "||" + section.id();
                    evidenceByPair
                            .computeIfAbsent(key, ignored -> new LinkedHashSet<>())
                            .addAll(matches);
                }
            }
        }

        List<DocumentLink> links = new ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : evidenceByPair.entrySet()) {
            String[] parts = entry.getKey().split("\\|\\|", 2);
            links.add(
                    new DocumentLink(
                            parts[0],
                            parts[1],
                            LinkMatchType.EXACT,
                            1.0,
                            false,
                            List.copyOf(entry.getValue())));
        }
        return links;
    }

    private List<String> matchArtifact(CodeArtifact artifact, MarkdownSection section) {
        List<String> evidence = new ArrayList<>();
        String modulePrefix = "root".equals(artifact.module()) ? "" : "/" + artifact.module();

        for (MarkdownReference ref : section.references()) {
            if (ref.type() == ReferenceType.ENDPOINT_PATH
                    && artifact.kind() == ArtifactKind.ENDPOINT) {
                String refPath = StableIdFactory.normalizePath(ref.target());
                for (String endpointPath : artifact.endpointPaths()) {
                    String normalizedEndpoint = StableIdFactory.normalizePath(endpointPath);
                    if (refPath.equals(normalizedEndpoint)
                            || (!modulePrefix.isEmpty()
                                    && refPath.equals(
                                            StableIdFactory.normalizePath(
                                                    modulePrefix + normalizedEndpoint)))) {
                        evidence.add(
                                "Exact endpoint match '"
                                        + ref.target()
                                        + "' at "
                                        + section.filePath()
                                        + ":"
                                        + ref.lineNumber());
                    }
                }
            } else if (ref.type() == ReferenceType.CODE_SYMBOL) {
                if (matchesSymbol(artifact, ref.target())) {
                    evidence.add(
                            "Exact symbol match '"
                                    + ref.target()
                                    + "' at "
                                    + section.filePath()
                                    + ":"
                                    + ref.lineNumber());
                }
            } else if (ref.type() == ReferenceType.FILE_PATH
                    && artifact.kind() == ArtifactKind.TYPE) {
                String normalizedRef = ref.target().replace('\\', '/');
                if (artifact.filePath().endsWith(normalizedRef)
                        || normalizedRef.endsWith(artifact.filePath())) {
                    evidence.add(
                            "Exact file path match '"
                                    + ref.target()
                                    + "' at "
                                    + section.filePath()
                                    + ":"
                                    + ref.lineNumber());
                }
            } else if (ref.type() == ReferenceType.CLI_COMMAND && artifact.cliEntryPoint()) {
                String cmd = ref.target().toLowerCase(Locale.ROOT);
                if (cmd.contains("spring-boot:run")
                        || cmd.contains("java -jar")
                        || cmd.contains(artifact.module().toLowerCase(Locale.ROOT))) {
                    evidence.add(
                            "Exact CLI command match '"
                                    + ref.target()
                                    + "' at "
                                    + section.filePath()
                                    + ":"
                                    + ref.lineNumber());
                }
            }
        }
        return evidence;
    }

    public static boolean matchesSymbol(CodeArtifact artifact, String target) {
        int separator = target.indexOf('#');
        if (separator < 0) {
            return target.equals(artifact.name())
                    || target.equals(
                            artifact.metadata().getOrDefault("fqcn", artifact.signature()));
        }
        String owner = artifact.metadata().get("ownerFqcn");
        return owner != null
                && target.substring(separator + 1).equals(artifact.name())
                && (target.substring(0, separator).equals(owner)
                        || target.substring(0, separator)
                                .equals(owner.substring(owner.lastIndexOf('.') + 1)));
    }

    private List<String> matchConfig(ConfigPropertyEntry config, MarkdownSection section) {
        List<String> evidence = new ArrayList<>();
        for (MarkdownReference ref : section.references()) {
            if (ref.type() == ReferenceType.CONFIG_KEY) {
                String canonicalRef = StableIdFactory.canonicalizeConfigKey(ref.target());
                if (!canonicalRef.isEmpty() && canonicalRef.equals(config.canonicalKey())) {
                    evidence.add(
                            "Exact config key match '"
                                    + ref.target()
                                    + "' at "
                                    + section.filePath()
                                    + ":"
                                    + ref.lineNumber());
                }
            }
        }
        return evidence;
    }

    static String inferDocModule(String filePath) {
        String normalized = filePath.replace('\\', '/');
        String sddPrefix = "docs/sdd/services/";
        if (normalized.startsWith(sddPrefix)) {
            String rest = normalized.substring(sddPrefix.length());
            int slash = rest.indexOf('/');
            return slash > 0 ? rest.substring(0, slash) : "root";
        }
        return RepoScanner.inferModule(normalized);
    }

    static boolean moduleMatches(String artifactModule, String docModule) {
        if ("root".equals(docModule) || "root".equals(artifactModule)) {
            return true;
        }
        if ("config-server".equals(artifactModule) && !"root".equals(docModule)) {
            return true;
        }
        return artifactModule.equals(docModule);
    }
}
