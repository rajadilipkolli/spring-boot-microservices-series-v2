package com.example.retailstore.webapp.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record BulkTenantReassignmentRequest(
        @NotEmpty(message = "At least one username must be selected")
        List<@NotBlank(message = "Username must not be blank") String> usernames,

        @NotBlank(message = "Tenant ID is required")
        @Size(max = 64, message = "Tenant ID must be at most 64 characters")
        @Pattern(
                regexp = "^[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}$",
                message = "Tenant ID must start with alphanumeric and contain only letters, digits, '.', '_', or '-'")
        String tenantId) {}
