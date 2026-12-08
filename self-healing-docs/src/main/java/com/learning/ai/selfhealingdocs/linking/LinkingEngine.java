/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.linking;

import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry;
import com.learning.ai.selfhealingdocs.model.DocumentLink;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Runs module-scoped exact linking first, then semantic fallback for unlinked items. */
@Component
public class LinkingEngine {

    private final ExactLinker exactLinker;
    private final SemanticLinker semanticLinker;

    public LinkingEngine(ExactLinker exactLinker, SemanticLinker semanticLinker) {
        this.exactLinker = exactLinker;
        this.semanticLinker = semanticLinker;
    }

    public List<DocumentLink> link(
            List<CodeArtifact> artifacts,
            List<ConfigPropertyEntry> configProperties,
            List<MarkdownSection> sections,
            List<ExtractionDiagnostic> diagnostics) {
        List<DocumentLink> exactLinks = exactLinker.link(artifacts, configProperties, sections);
        List<DocumentLink> semanticLinks =
                semanticLinker.linkUnlinked(
                        artifacts, configProperties, sections, exactLinks, diagnostics);

        Map<String, DocumentLink> deduplicated = new LinkedHashMap<>();
        for (DocumentLink link : exactLinks) {
            deduplicated.put(link.artifactId() + "||" + link.sectionId(), link);
        }
        for (DocumentLink link : semanticLinks) {
            deduplicated.putIfAbsent(link.artifactId() + "||" + link.sectionId(), link);
        }
        return new ArrayList<>(deduplicated.values());
    }
}
