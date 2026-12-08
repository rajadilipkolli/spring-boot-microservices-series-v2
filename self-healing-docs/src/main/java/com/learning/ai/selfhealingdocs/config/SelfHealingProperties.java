/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "self-healing")
public class SelfHealingProperties {

    public enum ScanMode {
        INDEX,
        PR,
        FULL
    }

    public enum MergeMethod {
        MERGE,
        SQUASH,
        REBASE
    }

    @NotNull private ScanMode mode = ScanMode.INDEX;

    @NotBlank private String chatProvider = "ollama";

    @NotBlank private String chatModel = "llama3.2";

    @NotBlank private String embeddingModel = "nomic-embed-text";

    @DecimalMin("0.0") @DecimalMax("1.0") private double confidenceThreshold = 0.80;

    @DecimalMin("0.0") @DecimalMax("1.0") private double minLinkSimilarity = 0.72;

    @Min(1) private int maxSections = 10;

    @DecimalMin("0.0") @DecimalMax("1.0") private double changedLineRatioThreshold = 0.35;

    private boolean semanticLinkingEnabled = true;

    private boolean autoMerge = false;

    @NotNull private MergeMethod mergeMethod = MergeMethod.SQUASH;

    @NotBlank private String repoRoot = ".";

    @NotBlank private String outputDir = ".self-healing-docs";

    private String baseSha;

    private String headSha;

    private Integer prNumber;

    public ScanMode getMode() {
        return mode;
    }

    public void setMode(ScanMode mode) {
        this.mode = mode;
    }

    public String getChatProvider() {
        return chatProvider;
    }

    public void setChatProvider(String chatProvider) {
        this.chatProvider = chatProvider;
    }

    public String getChatModel() {
        return chatModel;
    }

    public void setChatModel(String chatModel) {
        this.chatModel = chatModel;
    }

    public String getEmbeddingModel() {
        return embeddingModel;
    }

    public void setEmbeddingModel(String embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    public double getConfidenceThreshold() {
        return confidenceThreshold;
    }

    public void setConfidenceThreshold(double confidenceThreshold) {
        this.confidenceThreshold = confidenceThreshold;
    }

    public double getMinLinkSimilarity() {
        return minLinkSimilarity;
    }

    public void setMinLinkSimilarity(double minLinkSimilarity) {
        this.minLinkSimilarity = minLinkSimilarity;
    }

    public int getMaxSections() {
        return maxSections;
    }

    public void setMaxSections(int maxSections) {
        this.maxSections = maxSections;
    }

    public double getChangedLineRatioThreshold() {
        return changedLineRatioThreshold;
    }

    public void setChangedLineRatioThreshold(double changedLineRatioThreshold) {
        this.changedLineRatioThreshold = changedLineRatioThreshold;
    }

    public boolean isSemanticLinkingEnabled() {
        return semanticLinkingEnabled;
    }

    public void setSemanticLinkingEnabled(boolean semanticLinkingEnabled) {
        this.semanticLinkingEnabled = semanticLinkingEnabled;
    }

    public boolean isAutoMerge() {
        return autoMerge;
    }

    public void setAutoMerge(boolean autoMerge) {
        this.autoMerge = autoMerge;
    }

    public MergeMethod getMergeMethod() {
        return mergeMethod;
    }

    public void setMergeMethod(MergeMethod mergeMethod) {
        this.mergeMethod = mergeMethod;
    }

    public String getRepoRoot() {
        return repoRoot;
    }

    public void setRepoRoot(String repoRoot) {
        this.repoRoot = repoRoot;
    }

    public String getOutputDir() {
        return outputDir;
    }

    public void setOutputDir(String outputDir) {
        this.outputDir = outputDir;
    }

    public String getBaseSha() {
        return baseSha;
    }

    public void setBaseSha(String baseSha) {
        this.baseSha = baseSha;
    }

    public String getHeadSha() {
        return headSha;
    }

    public void setHeadSha(String headSha) {
        this.headSha = headSha;
    }

    public Integer getPrNumber() {
        return prNumber;
    }

    public void setPrNumber(Integer prNumber) {
        this.prNumber = prNumber;
    }
}
