/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record VerificationResult(
        String candidateId,
        String sectionId,
        boolean stale,
        double rawConfidence,
        double adjustedConfidence,
        List<LocatedMismatch> locatedMismatches,
        String explanation,
        boolean error,
        boolean routeToHumanReview) {

    public record LocatedMismatch(
            @NotBlank String location, @NotBlank String issue, String expected, String actual) {}

    public record StalenessVerdict(
            @NotNull Boolean stale,
            @NotNull @DecimalMin("0.0") @DecimalMax("1.0") Double confidence,
            List<@NotNull @Valid LocatedMismatch> locatedMismatches,
            @NotBlank String explanation) {}
}
