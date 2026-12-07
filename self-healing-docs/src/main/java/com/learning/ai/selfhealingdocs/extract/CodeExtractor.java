/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.extract;

import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import java.nio.file.Path;
import java.util.List;

/** Extracts structured code artifacts and diagnostics without compiling target sources. */
public interface CodeExtractor {

    record ExtractionResult(List<CodeArtifact> artifacts, List<ExtractionDiagnostic> diagnostics) {}

    ExtractionResult extract(Path repoRoot);

    ExtractionResult extractFile(String module, String repoRelativePath, String sourceCode);
}
