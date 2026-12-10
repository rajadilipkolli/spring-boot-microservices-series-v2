/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

public record GitEventContext(
        String baseSha,
        String headSha,
        Integer prNumber,
        boolean fullScan,
        boolean forkPr,
        String actor,
        String headRef,
        String baseRef,
        String headRepoFullName,
        String baseRepoFullName,
        boolean headTag) {

    public GitEventContext(
            String baseSha,
            String headSha,
            Integer prNumber,
            boolean fullScan,
            boolean forkPr,
            String actor,
            String headRef,
            String baseRef,
            String headRepoFullName,
            String baseRepoFullName) {
        this(
                baseSha,
                headSha,
                prNumber,
                fullScan,
                forkPr,
                actor,
                headRef,
                baseRef,
                headRepoFullName,
                baseRepoFullName,
                false);
    }
}
