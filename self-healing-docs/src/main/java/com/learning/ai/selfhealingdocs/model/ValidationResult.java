/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.model;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record ValidationResult(
        @NotNull Boolean approved,
        @NotNull @DecimalMin("0.0") @DecimalMax("1.0") Double confidence,
        List<String> issues,
        @NotNull Boolean introducesUnsupportedClaims) {}
