/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import java.util.List;
import java.util.Map;

public record CodeArtifact(
        String id,
        ArtifactKind kind,
        String module,
        String filePath,
        String name,
        String signature,
        String javadoc,
        List<String> httpMethods,
        List<String> endpointPaths,
        List<String> securityAnnotations,
        List<String> requestParameters,
        boolean cliEntryPoint,
        String fingerprint,
        LineSpan span,
        Map<String, String> metadata) {

    public enum ArtifactKind {
        TYPE,
        METHOD,
        ENDPOINT,
        CLI_ENTRYPOINT
    }
}
