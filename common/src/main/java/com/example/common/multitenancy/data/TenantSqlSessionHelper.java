/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.data;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantException;
import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.TenantValidator;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.regex.Pattern;

/**
 * Shared SQL session helpers for PostgreSQL Row-Level Security (RLS) using {@code SET LOCAL}. Both
 * the setting name and tenant identifier are strictly validated against safe character allow-lists
 * before constructing SQL.
 */
public final class TenantSqlSessionHelper {

    private static final Pattern SETTING_NAME_PATTERN =
            Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_.]{0,63}$");

    private TenantSqlSessionHelper() {}

    /**
     * Builds a PostgreSQL {@code SET LOCAL} statement for the given tenant and setting name.
     *
     * @param properties multitenancy configuration
     * @param tenantId tenant identifier
     * @return validated SQL statement
     */
    public static String buildSetLocalSql(TenantProperties properties, String tenantId) {
        String settingName = properties.getRlsSettingName();
        if (!SETTING_NAME_PATTERN.matcher(settingName).matches()) {
            throw new TenantException("Invalid RLS setting name: " + settingName);
        }
        TenantValidator.validate(tenantId, properties.getAllowedTenants());
        return "SET LOCAL " + settingName + " = '" + tenantId + "'";
    }

    /**
     * Applies the active {@link TenantContext} to {@code connection} using {@code SET LOCAL} when
     * {@link TenantProperties#isRlsEnabled()} is true and a tenant is bound.
     *
     * @param connection active JDBC connection
     * @param properties multitenancy configuration
     * @throws SQLException if executing the session statement fails
     */
    public static void applyJdbcTenant(Connection connection, TenantProperties properties)
            throws SQLException {
        if (!properties.isRlsEnabled()) {
            return;
        }
        var tenantId = TenantContext.getTenantId();
        if (tenantId.isEmpty()) {
            return;
        }
        String sql = buildSetLocalSql(properties, tenantId.get());
        try (Statement stmt = connection.createStatement()) {
            stmt.execute(sql);
        }
    }
}
