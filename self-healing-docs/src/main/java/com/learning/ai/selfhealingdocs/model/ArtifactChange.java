/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;

public record ArtifactChange(
        String artifactId,
        String renamedFromId,
        ChangeType changeType,
        ChangeKind changeKind,
        String module,
        String oldPath,
        String newPath,
        String oldCode,
        String newCode,
        boolean inferred,
        CodeArtifact baseArtifact,
        CodeArtifact headArtifact,
        ConfigPropertyEntry baseConfig,
        ConfigPropertyEntry headConfig) {

    public enum ChangeType {
        API(300.0),
        CONFIGURATION(200.0),
        FEATURE(100.0);

        private final double rankWeight;

        ChangeType(double rankWeight) {
            this.rankWeight = rankWeight;
        }

        public double rankWeight() {
            return rankWeight;
        }
    }
}
