/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy;

import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Validates tenant identifiers against a strict character allow-list and optional configured
 * allowed-tenant set.
 */
public final class TenantValidator {

    private static final Pattern TENANT_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    private TenantValidator() {}

    /**
     * Resolves and validates a candidate tenant ID, falling back to {@link
     * TenantProperties#getDefaultTenant()} only in non-strict mode when {@code candidate} is null
     * or blank.
     *
     * @param candidate raw tenant identifier from request, JWT, or message header
     * @param properties multitenancy configuration
     * @return validated tenant identifier, or {@code null} when non-strict and no default is set
     * @throws TenantException if invalid or missing in strict mode
     */
    public static @Nullable String resolveAndValidate(
            @Nullable String candidate, TenantProperties properties) {
        String resolved = candidate;
        if (resolved == null || resolved.isBlank()) {
            if (properties.isStrict()) {
                throw new TenantException("Missing required tenant identifier");
            }
            resolved = properties.getDefaultTenant();
            if (resolved == null || resolved.isBlank()) {
                return null;
            }
        } else {
            resolved = resolved.trim();
        }

        validate(resolved, properties.getAllowedTenants());
        return resolved;
    }

    /**
     * Validates that {@code tenantId} matches {@code ^[a-zA-Z0-9_-]{1,64}$} and, if {@code
     * allowedTenants} is non-empty, is contained in it.
     *
     * @param tenantId tenant identifier to validate
     * @param allowedTenants optional allow-list
     */
    public static void validate(String tenantId, Set<String> allowedTenants) {
        if (!TENANT_ID_PATTERN.matcher(tenantId).matches()) {
            throw new TenantException("Invalid tenant identifier format");
        }
        if (!allowedTenants.isEmpty() && !allowedTenants.contains(tenantId)) {
            throw new TenantException("Tenant identifier is not allowed: " + tenantId);
        }
    }
}
