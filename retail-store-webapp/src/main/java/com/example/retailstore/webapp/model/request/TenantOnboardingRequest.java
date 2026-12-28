package com.example.retailstore.webapp.model.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record TenantOnboardingRequest(
        @NotBlank
        @Pattern(
                regexp = "^[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}$",
                message =
                        "Tenant ID must be 1-64 characters, start with a letter or digit, and contain only letters, digits, underscores, or hyphens")
        String tenantId,

        @NotBlank
        @Pattern(
                regexp = "^[a-zA-Z0-9._-]{3,20}$",
                message =
                        "Username must be 3-20 characters and contain only letters, numbers, dots, underscores or hyphens")
        String username,

        @NotBlank @Email String email,
        @NotBlank @Size(min = 1, max = 50) String firstName,
        @NotBlank @Size(min = 1, max = 50) String lastName,

        @NotBlank
        @Pattern(
                regexp = "^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[@#$%^&+=])(?=\\S+$).{8,}$",
                message =
                        "Password must be at least 8 characters and include uppercase, lowercase, numbers and special characters")
        String password,

        Long phone,
        @NotBlank String addressLine1,
        String addressLine2,
        @NotBlank String city,
        @NotBlank String state,
        @NotBlank String zipCode,
        @NotBlank String country,

        @DecimalMin(value = "0.01", message = "Initial balance must be positive")
        BigDecimal initialBalance) {}
