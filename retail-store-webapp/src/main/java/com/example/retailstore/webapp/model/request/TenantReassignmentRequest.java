package com.example.retailstore.webapp.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TenantReassignmentRequest(
        @NotBlank(message = "Tenant ID is required")
        @Size(max = 64, message = "Tenant ID must be at most 64 characters")
        @Pattern(
                regexp = "^[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}$",
                message = "Tenant ID must start with alphanumeric and contain only letters, digits, '.', '_', or '-'")
        String tenantId) {}
