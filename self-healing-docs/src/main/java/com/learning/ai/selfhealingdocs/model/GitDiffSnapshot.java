/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import java.util.List;
import java.util.Map;

public record GitDiffSnapshot(
        GitEventContext eventContext,
        List<ChangedFile> changedFiles,
        Map<String, String> renameMap,
        Map<String, String> headMarkdownBlobs,
        Map<String, String> unchangedConfigBlobs) {

    public GitDiffSnapshot(
            GitEventContext eventContext,
            List<ChangedFile> changedFiles,
            Map<String, String> renameMap,
            Map<String, String> headMarkdownBlobs) {
        this(eventContext, changedFiles, renameMap, headMarkdownBlobs, Map.of());
    }

    public enum ChangeKind {
        ADDED,
        MODIFIED,
        REMOVED,
        RENAMED,
        UNCHANGED
    }

    public record ChangedFile(
            String oldPath,
            String newPath,
            ChangeKind changeKind,
            boolean renamed,
            String baseContent,
            String headContent) {}
}
