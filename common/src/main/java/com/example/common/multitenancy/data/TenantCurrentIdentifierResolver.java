/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.data;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.TenantValidator;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;

/**
 * Hibernate {@link CurrentTenantIdentifierResolver} backed by {@link TenantContext}, supporting
 * {@code @TenantId} discriminator multitenancy in JPA services.
 */
public class TenantCurrentIdentifierResolver implements CurrentTenantIdentifierResolver<String> {

    private final TenantProperties properties;

    public TenantCurrentIdentifierResolver(TenantProperties properties) {
        this.properties = properties;
    }

    @Override
    public String resolveCurrentTenantIdentifier() {
        return TenantContext.getTenantId()
                .orElseGet(() -> {
                    String fallback = properties.getDefaultTenant();
                    if (!properties.isStrict() && (fallback == null || fallback.isBlank())) {
                        fallback = "default";
                    }
                    return TenantValidator.resolveAndValidate(fallback, properties);
                });
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return true;
    }
}
