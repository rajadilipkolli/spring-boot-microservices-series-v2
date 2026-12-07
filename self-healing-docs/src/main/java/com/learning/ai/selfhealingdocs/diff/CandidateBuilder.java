/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.diff;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.linking.StableIdFactory;
import com.learning.ai.selfhealingdocs.markdown.MarkdownParser;
import com.learning.ai.selfhealingdocs.model.ArtifactChange;
import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry;
import com.learning.ai.selfhealingdocs.model.DeterministicMismatch;
import com.learning.ai.selfhealingdocs.model.DeterministicMismatch.MismatchType;
import com.learning.ai.selfhealingdocs.model.DocumentLink;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;
import com.learning.ai.selfhealingdocs.model.MappingDocument;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import com.learning.ai.selfhealingdocs.model.MarkdownSection.MarkdownReference;
import com.learning.ai.selfhealingdocs.model.MarkdownSection.ReferenceType;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate.CandidateRankingResult;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate.SkippedCandidate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Resolves artifact-to-section links (including renames and PR-updated head docs), collects
 * deterministic hard-evidence mismatches, ranks candidates, and enforces {@code max-sections}.
 */
@Service
public class CandidateBuilder {

    private final SelfHealingProperties properties;
    private final MarkdownParser markdownParser;

    public CandidateBuilder(SelfHealingProperties properties, MarkdownParser markdownParser) {
        this.properties = properties;
        this.markdownParser = markdownParser;
    }

    public CandidateRankingResult buildCandidates(
            MappingDocument mapping, GitDiffSnapshot snapshot, List<ArtifactChange> changes) {
        Map<String, MarkdownSection> headSectionsById = resolveHeadSections(mapping, snapshot);
        Map<String, List<DocumentLink>> linksByArtifactId = new LinkedHashMap<>();
        for (DocumentLink link : mapping.links()) {
            linksByArtifactId
                    .computeIfAbsent(link.artifactId(), ignored -> new ArrayList<>())
                    .add(link);
        }

        List<VerificationCandidate> allCandidates = new ArrayList<>();
        for (ArtifactChange change : changes) {
            List<DocumentLink> resolvedLinks = new ArrayList<>();
            List<DocumentLink> direct = linksByArtifactId.get(change.artifactId());
            if (direct != null) {
                resolvedLinks.addAll(direct);
            }
            boolean viaRename = false;
            if (change.renamedFromId() != null) {
                List<DocumentLink> renamedLinks = linksByArtifactId.get(change.renamedFromId());
                if (renamedLinks != null) {
                    resolvedLinks.addAll(renamedLinks);
                    viaRename = true;
                }
            }

            for (DocumentLink link : resolvedLinks) {
                MarkdownSection section = headSectionsById.get(link.sectionId());
                if (section == null) {
                    continue;
                }
                List<DeterministicMismatch> hardEvidence =
                        collectDeterministicMismatches(change, section);
                boolean inferredLink = link.inferred() || change.inferred() || viaRename;
                double rankScore =
                        scoreCandidate(
                                change, hardEvidence.size(), link.confidence(), inferredLink);
                String candidateId = change.artifactId() + "->" + section.id();

                allCandidates.add(
                        new VerificationCandidate(
                                candidateId,
                                section.id(),
                                section.filePath(),
                                section.headingPath(),
                                section.ownSpan().startLine(),
                                section.ownSpan().endLine(),
                                formatNumberedLines(
                                        section.rawContent(), section.ownSpan().startLine()),
                                change,
                                link.confidence(),
                                inferredLink,
                                link.evidence(),
                                hardEvidence,
                                rankScore));
            }
        }

        allCandidates.sort(
                Comparator.comparingDouble(VerificationCandidate::rankScore)
                        .reversed()
                        .thenComparing(VerificationCandidate::sectionId)
                        .thenComparing(VerificationCandidate::candidateId));

        int maxSections = Math.max(1, properties.getMaxSections());
        List<VerificationCandidate> selected = new ArrayList<>();
        List<SkippedCandidate> skipped = new ArrayList<>();
        Map<String, Boolean> selectedSections = new LinkedHashMap<>();

        for (VerificationCandidate candidate : allCandidates) {
            if (selectedSections.containsKey(candidate.sectionId())
                    || selectedSections.size() < maxSections) {
                selectedSections.put(candidate.sectionId(), Boolean.TRUE);
                selected.add(candidate);
            } else {
                skipped.add(
                        new SkippedCandidate(
                                candidate.sectionId(),
                                candidate.change().artifactId(),
                                candidate.change().changeType(),
                                candidate.rankScore(),
                                "Exceeded max-sections limit of " + maxSections));
            }
        }

        return new CandidateRankingResult(selected, skipped);
    }

    private Map<String, MarkdownSection> resolveHeadSections(
            MappingDocument mapping, GitDiffSnapshot snapshot) {
        Map<String, MarkdownSection> sectionsById = new LinkedHashMap<>();
        for (MarkdownSection section : mapping.sections()) {
            sectionsById.put(section.id(), section);
        }

        for (Map.Entry<String, String> entry : snapshot.headMarkdownBlobs().entrySet()) {
            String path = entry.getKey();
            sectionsById.entrySet().removeIf(e -> path.equals(e.getValue().filePath()));
            for (MarkdownSection updated : markdownParser.parse(path, entry.getValue())) {
                sectionsById.put(updated.id(), updated);
            }
        }
        return sectionsById;
    }

    List<DeterministicMismatch> collectDeterministicMismatches(
            ArtifactChange change, MarkdownSection section) {
        List<DeterministicMismatch> mismatches = new ArrayList<>();

        if (change.baseArtifact() != null) {
            CodeArtifact base = change.baseArtifact();
            CodeArtifact head = change.headArtifact();
            String modulePrefix = "root".equals(base.module()) ? "" : "/" + base.module();

            if (change.changeKind() == ChangeKind.REMOVED) {
                for (MarkdownReference ref : section.references()) {
                    if (ref.type() == ReferenceType.CODE_SYMBOL
                            && (ref.target().equals(base.name())
                                    || ref.target().equals(base.signature())
                                    || (base.kind() == ArtifactKind.METHOD
                                            && ref.target().endsWith("#" + base.name())))) {
                        mismatches.add(
                                new DeterministicMismatch(
                                        MismatchType.REMOVED_SYMBOL,
                                        change.artifactId(),
                                        section.id(),
                                        ref.lineNumber(),
                                        "Document references removed symbol '" + ref.target() + "'",
                                        "(removed)",
                                        ref.target()));
                    } else if (ref.type() == ReferenceType.ENDPOINT_PATH
                            && matchesArtifactEndpoint(base, modulePrefix, ref.target())) {
                        mismatches.add(
                                new DeterministicMismatch(
                                        MismatchType.ENDPOINT_DRIFT,
                                        change.artifactId(),
                                        section.id(),
                                        ref.lineNumber(),
                                        "Document references removed endpoint '"
                                                + ref.target()
                                                + "'",
                                        "(removed)",
                                        ref.target()));
                    }
                }
            } else if (head != null) {
                for (String oldPath : base.endpointPaths()) {
                    if (!head.endpointPaths().contains(oldPath)) {
                        for (MarkdownReference ref : section.references()) {
                            if (ref.type() == ReferenceType.ENDPOINT_PATH
                                    && pathsEquivalent(modulePrefix, oldPath, ref.target())) {
                                String expected =
                                        head.endpointPaths().isEmpty()
                                                ? "(none)"
                                                : String.join(", ", head.endpointPaths());
                                mismatches.add(
                                        new DeterministicMismatch(
                                                MismatchType.ENDPOINT_DRIFT,
                                                change.artifactId(),
                                                section.id(),
                                                ref.lineNumber(),
                                                "Endpoint path changed from '"
                                                        + oldPath
                                                        + "' to '"
                                                        + expected
                                                        + "'",
                                                expected,
                                                ref.target()));
                            }
                        }
                    }
                }
            }
        }

        if (change.baseConfig() != null && change.headConfig() != null) {
            ConfigPropertyEntry baseCfg = change.baseConfig();
            ConfigPropertyEntry headCfg = change.headConfig();
            String oldDefault = baseCfg.resolvedDefault();
            String newDefault = headCfg.resolvedDefault();
            if (oldDefault != null && newDefault != null && !oldDefault.equals(newDefault)) {
                findKeyAssociatedDefaultDriftLine(section, headCfg, oldDefault, newDefault)
                        .ifPresent(line ->
                                mismatches.add(
                                        new DeterministicMismatch(
                                                MismatchType.DEFAULT_DRIFT,
                                                change.artifactId(),
                                                section.id(),
                                                line,
                                                "Config default for '"
                                                        + headCfg.rawKey()
                                                        + "' changed from '"
                                                        + oldDefault
                                                        + "' to '"
                                                        + newDefault
                                                        + "'",
                                                newDefault,
                                                oldDefault)));
            }
        }
        return mismatches;
    }

    private static Optional<Integer> findKeyAssociatedDefaultDriftLine(
            MarkdownSection section,
            ConfigPropertyEntry config,
            String oldDefault,
            String newDefault) {
        String rawContent = section.rawContent();
        if (rawContent == null || rawContent.isEmpty()) {
            return Optional.empty();
        }
        String[] lines = rawContent.split("\\R", -1);
        List<Integer> keyLines = new ArrayList<>();
        for (MarkdownReference ref : section.references()) {
            if (ref.type() == ReferenceType.CONFIG_KEY
                    && StableIdFactory.canonicalizeConfigKey(ref.target())
                            .equals(config.canonicalKey())) {
                keyLines.add(ref.lineNumber());
            }
        }
        if (keyLines.isEmpty()) {
            return Optional.empty();
        }

        Pattern oldValPattern = valueTokenPattern(oldDefault);
        Pattern newValPattern = valueTokenPattern(newDefault);
        for (int lineNumber : keyLines) {
            int idx = lineNumber - section.ownSpan().startLine();
            if (idx < 0 || idx >= lines.length) {
                continue;
            }
            String lineText = lines[idx];
            if (oldValPattern.matcher(lineText).find() && !newValPattern.matcher(lineText).find()) {
                return Optional.of(lineNumber);
            }
        }
        return Optional.empty();
    }

    private static Pattern valueTokenPattern(String value) {
        return Pattern.compile("(?<![A-Za-z0-9_.-])" + Pattern.quote(value) + "(?![A-Za-z0-9_.-])");
    }

    private static double scoreCandidate(
            ArtifactChange change, int hardEvidenceCount, double linkConfidence, boolean inferred) {
        double score = change.changeType().rankWeight();
        score += hardEvidenceCount * 50.0;
        score += linkConfidence * 20.0;
        if (inferred) {
            score -= 5.0;
        }
        return score;
    }

    private static boolean matchesArtifactEndpoint(
            CodeArtifact artifact, String modulePrefix, String docPath) {
        for (String endpointPath : artifact.endpointPaths()) {
            if (pathsEquivalent(modulePrefix, endpointPath, docPath)) {
                return true;
            }
        }
        return false;
    }

    private static boolean pathsEquivalent(
            String modulePrefix, String artifactPath, String docPath) {
        String normArt = StableIdFactory.normalizePath(artifactPath);
        String normDoc = StableIdFactory.normalizePath(docPath);
        if (normArt.equals(normDoc)) {
            return true;
        }
        return !modulePrefix.isEmpty()
                && StableIdFactory.normalizePath(modulePrefix + normArt).equals(normDoc);
    }

    static String formatNumberedLines(String rawContent, int startLine) {
        if (rawContent == null || rawContent.isEmpty()) {
            return "";
        }
        String[] lines = rawContent.split("\\R", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(String.format("%4d: %s", startLine + i, lines[i]));
        }
        return sb.toString();
    }
}
