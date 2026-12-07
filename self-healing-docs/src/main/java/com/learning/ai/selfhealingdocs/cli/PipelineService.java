/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.cli;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties.ScanMode;
import com.learning.ai.selfhealingdocs.diff.CandidateBuilder;
import com.learning.ai.selfhealingdocs.diff.ChangeDetectionService;
import com.learning.ai.selfhealingdocs.diff.GitDiffService;
import com.learning.ai.selfhealingdocs.extract.CodeExtractor;
import com.learning.ai.selfhealingdocs.extract.ConfigSchemaExtractor;
import com.learning.ai.selfhealingdocs.extract.RepoScanner;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher.GitHubPublishException;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher.PublishResult;
import com.learning.ai.selfhealingdocs.linking.LinkingEngine;
import com.learning.ai.selfhealingdocs.linking.MappingStore;
import com.learning.ai.selfhealingdocs.markdown.MarkdownParser;
import com.learning.ai.selfhealingdocs.model.ArtifactChange;
import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry;
import com.learning.ai.selfhealingdocs.model.DocumentLink;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic.DiagnosticSeverity;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot;
import com.learning.ai.selfhealingdocs.model.MappingDocument;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import com.learning.ai.selfhealingdocs.model.RepairDecision;
import com.learning.ai.selfhealingdocs.model.RepairDecision.DecisionOutcome;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate.CandidateRankingResult;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import com.learning.ai.selfhealingdocs.patch.RepairRouter;
import com.learning.ai.selfhealingdocs.report.SummaryWriter;
import com.learning.ai.selfhealingdocs.verify.StalenessVerifier;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.springframework.stereotype.Service;

/**
 * Orchestrates extraction, linking, change detection, staleness verification, repair routing,
 * summary writing, and guarded GitHub delivery.
 */
@Service
public class PipelineService {

    public record AnalysisRunResult(
            MappingDocument mapping,
            List<ArtifactChange> changes,
            CandidateRankingResult ranking,
            List<VerificationResult> verifications,
            List<RepairDecision> decisions,
            PublishResult publishResult,
            Path reportPath) {}

    private final SelfHealingProperties properties;
    private final CodeExtractor codeExtractor;
    private final ConfigSchemaExtractor configSchemaExtractor;
    private final MarkdownParser markdownParser;
    private final LinkingEngine linkingEngine;
    private final MappingStore mappingStore;
    private final GitDiffService gitDiffService;
    private final ChangeDetectionService changeDetectionService;
    private final CandidateBuilder candidateBuilder;
    private final StalenessVerifier stalenessVerifier;
    private final RepairRouter repairRouter;
    private final GitHubPublisher gitHubPublisher;
    private final SummaryWriter summaryWriter;
    private final RepoScanner repoScanner = new RepoScanner();

    public PipelineService(
            SelfHealingProperties properties,
            CodeExtractor codeExtractor,
            ConfigSchemaExtractor configSchemaExtractor,
            MarkdownParser markdownParser,
            LinkingEngine linkingEngine,
            MappingStore mappingStore,
            GitDiffService gitDiffService,
            ChangeDetectionService changeDetectionService,
            CandidateBuilder candidateBuilder,
            StalenessVerifier stalenessVerifier,
            RepairRouter repairRouter,
            GitHubPublisher gitHubPublisher,
            SummaryWriter summaryWriter) {
        this.properties = properties;
        this.codeExtractor = codeExtractor;
        this.configSchemaExtractor = configSchemaExtractor;
        this.markdownParser = markdownParser;
        this.linkingEngine = linkingEngine;
        this.mappingStore = mappingStore;
        this.gitDiffService = gitDiffService;
        this.changeDetectionService = changeDetectionService;
        this.candidateBuilder = candidateBuilder;
        this.stalenessVerifier = stalenessVerifier;
        this.repairRouter = repairRouter;
        this.gitHubPublisher = gitHubPublisher;
        this.summaryWriter = summaryWriter;
    }

    public MappingDocument runIndexAndLink() throws IOException {
        Path repoRoot = Path.of(properties.getRepoRoot()).toAbsolutePath().normalize();
        List<ExtractionDiagnostic> diagnostics = new ArrayList<>();

        CodeExtractor.ExtractionResult codeResult = codeExtractor.extract(repoRoot);
        diagnostics.addAll(codeResult.diagnostics());

        ConfigSchemaExtractor.ConfigExtractionResult configResult =
                configSchemaExtractor.extract(repoRoot);
        diagnostics.addAll(configResult.diagnostics());

        RepoScanner.RepoFiles repoFiles = repoScanner.scan(repoRoot);
        List<MarkdownSection> sections = new ArrayList<>();
        for (RepoScanner.SourceFile mdFile : repoFiles.markdownFiles()) {
            try {
                String content = Files.readString(mdFile.absolutePath(), StandardCharsets.UTF_8);
                sections.addAll(markdownParser.parse(mdFile.repoRelativePath(), content));
            } catch (IOException e) {
                diagnostics.add(
                        new ExtractionDiagnostic(
                                DiagnosticSeverity.ERROR,
                                "MarkdownParser",
                                mdFile.repoRelativePath(),
                                1,
                                "Failed to read Markdown file: " + e.getMessage()));
            }
        }

        var links =
                linkingEngine.link(
                        codeResult.artifacts(), configResult.properties(), sections, diagnostics);

        String headSha = resolveHeadSha(repoRoot);
        String baseSha =
                properties.getBaseSha() != null && !properties.getBaseSha().isBlank()
                        ? properties.getBaseSha()
                        : headSha;

        MappingDocument mapping =
                new MappingDocument(
                        MappingDocument.CURRENT_SCHEMA_VERSION,
                        Instant.now().toString(),
                        baseSha,
                        headSha,
                        codeResult.artifacts(),
                        configResult.properties(),
                        sections,
                        links,
                        diagnostics);

        Path outputDir = repoRoot.resolve(properties.getOutputDir());
        mappingStore.save(outputDir.resolve("mapping.json"), mapping);
        return mapping;
    }

    public AnalysisRunResult runFullPipeline() throws IOException {
        return runFullPipeline(true);
    }

    public AnalysisRunResult runFullPipeline(boolean publishToGitHub) throws IOException {
        Path repoRoot = Path.of(properties.getRepoRoot()).toAbsolutePath().normalize();
        MappingDocument mapping = runIndexAndLink();
        if (properties.getMode() == ScanMode.INDEX) {
            CandidateRankingResult emptyRanking = new CandidateRankingResult(List.of(), List.of());
            PublishResult skipped =
                    new PublishResult(true, false, "", false, "INDEX mode skips GitHub publishing");
            Path reportPath =
                    summaryWriter.write(
                            repoRoot,
                            mapping,
                            List.of(),
                            emptyRanking,
                            List.of(),
                            List.of(),
                            skipped);
            return new AnalysisRunResult(
                    mapping, List.of(), emptyRanking, List.of(), List.of(), skipped, reportPath);
        }

        Set<String> linkedPaths = collectLinkedPaths(mapping);
        GitDiffSnapshot diffSnapshot = gitDiffService.captureDiff(repoRoot, linkedPaths);
        List<ArtifactChange> changes =
                changeDetectionService.detectChanges(diffSnapshot, mapping.configProperties());
        MappingDocument enrichedMapping =
                enrichWithBaseLinks(repoRoot, mapping, diffSnapshot, changes);
        CandidateRankingResult ranking =
                candidateBuilder.buildCandidates(enrichedMapping, diffSnapshot, changes);

        List<VerificationResult> verifications = new ArrayList<>();
        for (VerificationCandidate candidate : ranking.selected()) {
            verifications.add(stalenessVerifier.verify(candidate));
        }

        Map<String, String> fileContents =
                loadMarkdownContents(repoRoot, diffSnapshot, ranking.selected());
        List<RepairDecision> decisions =
                repairRouter.routeAll(ranking.selected(), verifications, fileContents);

        long staleCount = verifications.stream().filter(VerificationResult::stale).count();
        long autoFixCount =
                decisions.stream().filter(d -> d.outcome() == DecisionOutcome.AUTO_FIX).count();
        long reviewCount =
                decisions.stream().filter(d -> d.outcome() == DecisionOutcome.HUMAN_REVIEW).count();
        String summaryBody =
                summaryWriter.buildMarkdownReport(
                        enrichedMapping,
                        changes,
                        ranking,
                        verifications,
                        decisions,
                        null,
                        staleCount,
                        autoFixCount,
                        reviewCount);

        PublishResult publishResult;
        try {
            publishResult =
                    publishToGitHub
                            ? gitHubPublisher.publish(
                                    diffSnapshot.eventContext(), decisions, summaryBody)
                            : new PublishResult(true, false, "", false, "Publishing disabled");
        } catch (IOException | RuntimeException publishEx) {
            String partialPrUrl =
                    publishEx instanceof GitHubPublishException gpe ? gpe.correctionPrUrl() : "";
            PublishResult failedPublish =
                    new PublishResult(
                            false,
                            false,
                            partialPrUrl,
                            false,
                            "Publishing failed: " + publishEx.getMessage());
            summaryWriter.write(
                    repoRoot,
                    enrichedMapping,
                    changes,
                    ranking,
                    verifications,
                    decisions,
                    failedPublish);
            throw publishEx;
        }

        Path reportPath =
                summaryWriter.write(
                        repoRoot,
                        enrichedMapping,
                        changes,
                        ranking,
                        verifications,
                        decisions,
                        publishResult);

        return new AnalysisRunResult(
                enrichedMapping,
                changes,
                ranking,
                verifications,
                decisions,
                publishResult,
                reportPath);
    }

    private MappingDocument enrichWithBaseLinks(
            Path repoRoot,
            MappingDocument headMapping,
            GitDiffSnapshot diffSnapshot,
            List<ArtifactChange> changes)
            throws IOException {
        Set<String> knownArtifactIds =
                headMapping.artifacts().stream().map(CodeArtifact::id).collect(Collectors.toSet());
        Set<String> knownConfigIds =
                headMapping.configProperties().stream()
                        .map(ConfigPropertyEntry::id)
                        .collect(Collectors.toSet());

        List<CodeArtifact> missingBaseArtifacts = new ArrayList<>();
        List<ConfigPropertyEntry> missingBaseConfigs = new ArrayList<>();
        for (ArtifactChange change : changes) {
            if (change.baseArtifact() != null && knownArtifactIds.add(change.baseArtifact().id())) {
                missingBaseArtifacts.add(change.baseArtifact());
            }
            if (change.baseConfig() != null && knownConfigIds.add(change.baseConfig().id())) {
                missingBaseConfigs.add(change.baseConfig());
            }
        }

        if (missingBaseArtifacts.isEmpty() && missingBaseConfigs.isEmpty()) {
            return headMapping;
        }

        List<ExtractionDiagnostic> diagnostics = new ArrayList<>(headMapping.diagnostics());
        List<DocumentLink> baseLinks =
                linkingEngine.link(
                        missingBaseArtifacts,
                        missingBaseConfigs,
                        headMapping.sections(),
                        diagnostics);

        List<CodeArtifact> mergedArtifacts = new ArrayList<>(headMapping.artifacts());
        mergedArtifacts.addAll(missingBaseArtifacts);
        List<ConfigPropertyEntry> mergedConfigs = new ArrayList<>(headMapping.configProperties());
        mergedConfigs.addAll(missingBaseConfigs);

        Map<String, DocumentLink> mergedLinks = new LinkedHashMap<>();
        for (DocumentLink link : headMapping.links()) {
            mergedLinks.put(link.artifactId() + "||" + link.sectionId(), link);
        }
        for (DocumentLink link : baseLinks) {
            mergedLinks.putIfAbsent(link.artifactId() + "||" + link.sectionId(), link);
        }

        String baseSha = diffSnapshot.eventContext().baseSha();
        MappingDocument enriched =
                new MappingDocument(
                        headMapping.schemaVersion(),
                        headMapping.generatedAt(),
                        baseSha != null && !baseSha.isBlank() ? baseSha : headMapping.baseSha(),
                        headMapping.headSha(),
                        mergedArtifacts,
                        mergedConfigs,
                        headMapping.sections(),
                        new ArrayList<>(mergedLinks.values()),
                        diagnostics);
        Path outputDir = repoRoot.resolve(properties.getOutputDir());
        mappingStore.save(outputDir.resolve("mapping.json"), enriched);
        return enriched;
    }

    private static Map<String, String> loadMarkdownContents(
            Path repoRoot, GitDiffSnapshot diffSnapshot, List<VerificationCandidate> candidates)
            throws IOException {
        Map<String, String> contents = new LinkedHashMap<>(diffSnapshot.headMarkdownBlobs());
        for (VerificationCandidate candidate : candidates) {
            String relPath = candidate.sectionFilePath();
            if (!contents.containsKey(relPath)) {
                Path abs = repoRoot.resolve(relPath);
                if (Files.isReadable(abs)) {
                    contents.put(relPath, Files.readString(abs, StandardCharsets.UTF_8));
                }
            }
        }
        return contents;
    }

    private static Set<String> collectLinkedPaths(MappingDocument mapping) {
        Set<String> linkedArtifactIds =
                mapping.links().stream().map(DocumentLink::artifactId).collect(Collectors.toSet());
        Set<String> linkedSectionIds =
                mapping.links().stream().map(DocumentLink::sectionId).collect(Collectors.toSet());

        Map<String, String> artifactPaths =
                mapping.artifacts().stream()
                        .collect(
                                Collectors.toMap(
                                        CodeArtifact::id, CodeArtifact::filePath, (a, b) -> a));
        Map<String, List<String>> configPaths =
                mapping.configProperties().stream()
                        .collect(
                                Collectors.toMap(
                                        ConfigPropertyEntry::id,
                                        c ->
                                                c.sources().stream()
                                                        .map(
                                                                ConfigPropertyEntry
                                                                                .ConfigValueSource
                                                                        ::filePath)
                                                        .toList(),
                                        (a, b) -> a));
        Map<String, String> sectionPaths =
                mapping.sections().stream()
                        .collect(
                                Collectors.toMap(
                                        MarkdownSection::id,
                                        MarkdownSection::filePath,
                                        (a, b) -> a));

        Set<String> paths = new LinkedHashSet<>();
        for (String id : linkedArtifactIds) {
            if (artifactPaths.containsKey(id)) {
                paths.add(artifactPaths.get(id));
            }
            if (configPaths.containsKey(id)) {
                paths.addAll(configPaths.get(id));
            }
        }
        for (String id : linkedSectionIds) {
            if (sectionPaths.containsKey(id)) {
                paths.add(sectionPaths.get(id));
            }
        }
        return paths;
    }

    private String resolveHeadSha(Path repoRoot) {
        if (properties.getHeadSha() != null && !properties.getHeadSha().isBlank()) {
            return properties.getHeadSha();
        }
        try (Git git = Git.open(repoRoot.toFile())) {
            ObjectId head = git.getRepository().resolve("HEAD");
            return head != null ? head.getName() : "unknown";
        } catch (IOException e) {
            return "unknown";
        }
    }
}
