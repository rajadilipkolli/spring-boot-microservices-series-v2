/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record CorrectionProposal(
        @NotEmpty List<@NotNull @Valid TextEdit> edits,
        @NotBlank String summary,
        boolean removalWithoutReplacement,
        boolean semanticOrUnitsMismatch) {

    public record TextEdit(
            @NotBlank String originalText,
            @NotNull String replacementText,
            @NotBlank String reason) {}
}
