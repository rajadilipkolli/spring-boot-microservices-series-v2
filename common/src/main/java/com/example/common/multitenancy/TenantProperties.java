/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuration properties for cross-cutting application and database multitenancy. */
@ConfigurationProperties(prefix = "app.multitenancy")
public class TenantProperties {

    private boolean enabled = true;
    private String headerName = "X-Tenant-Id";
    private String jwtClaimName = "tenant_id";
    private @Nullable String defaultTenant;
    private boolean strict = false;
    private Set<String> allowedTenants = new LinkedHashSet<>();
    private boolean rlsEnabled = false;
    private String rlsSettingName = "app.current_tenant";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getHeaderName() {
        return headerName;
    }

    public void setHeaderName(String headerName) {
        this.headerName = headerName;
    }

    public String getJwtClaimName() {
        return jwtClaimName;
    }

    public void setJwtClaimName(String jwtClaimName) {
        this.jwtClaimName = jwtClaimName;
    }

    public @Nullable String getDefaultTenant() {
        return defaultTenant;
    }

    public void setDefaultTenant(@Nullable String defaultTenant) {
        this.defaultTenant = defaultTenant;
    }

    public boolean isStrict() {
        return strict;
    }

    public void setStrict(boolean strict) {
        this.strict = strict;
    }

    public Set<String> getAllowedTenants() {
        return allowedTenants;
    }

    public void setAllowedTenants(Set<String> allowedTenants) {
        this.allowedTenants =
                allowedTenants == null
                        ? new LinkedHashSet<>()
                        : new LinkedHashSet<>(allowedTenants);
    }

    public boolean isRlsEnabled() {
        return rlsEnabled;
    }

    public void setRlsEnabled(boolean rlsEnabled) {
        this.rlsEnabled = rlsEnabled;
    }

    public String getRlsSettingName() {
        return rlsSettingName;
    }

    public void setRlsSettingName(String rlsSettingName) {
        this.rlsSettingName = rlsSettingName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof TenantProperties that)) {
            return false;
        }
        return enabled == that.enabled
                && strict == that.strict
                && rlsEnabled == that.rlsEnabled
                && Objects.equals(headerName, that.headerName)
                && Objects.equals(jwtClaimName, that.jwtClaimName)
                && Objects.equals(defaultTenant, that.defaultTenant)
                && Objects.equals(allowedTenants, that.allowedTenants)
                && Objects.equals(rlsSettingName, that.rlsSettingName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                enabled,
                headerName,
                jwtClaimName,
                defaultTenant,
                strict,
                allowedTenants,
                rlsEnabled,
                rlsSettingName);
    }
}
