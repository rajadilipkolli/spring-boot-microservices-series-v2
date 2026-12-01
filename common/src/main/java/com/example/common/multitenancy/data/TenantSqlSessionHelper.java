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
import org.jspecify.annotations.Nullable;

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
        if (connection.getAutoCommit()) {
            throw new SQLException("SET LOCAL requires an active transaction");
        }
        setLocal(connection, buildSetLocalSql(properties, tenantId.get()));
    }

    /**
     * Starts a local transaction only when RLS needs one and the connection is in auto-commit mode.
     * The caller must finish any transaction returned by this method before releasing the
     * connection.
     */
    static @Nullable LocalTransaction beginStatement(
            Connection connection, TenantProperties properties) throws SQLException {
        var tenant = TenantContext.getTenantId();
        if (!properties.isRlsEnabled() || tenant.isEmpty()) {
            return null;
        }
        String sql = buildSetLocalSql(properties, tenant.get());
        LocalTransaction transaction = null;
        if (connection.getAutoCommit()) {
            connection.setAutoCommit(false);
            transaction = new LocalTransaction(connection);
        }
        try {
            setLocal(connection, sql);
            return transaction;
        } catch (SQLException | RuntimeException ex) {
            if (transaction != null) {
                try {
                    transaction.finish(false);
                } catch (SQLException cleanup) {
                    ex.addSuppressed(cleanup);
                }
            }
            throw ex;
        }
    }

    private static void setLocal(Connection connection, String sql) throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute(sql);
        }
    }

    record LocalTransaction(Connection connection) {

        void finish(boolean success) throws SQLException {
            if (success) {
                try {
                    connection.commit();
                } catch (SQLException ex) {
                    try {
                        finish(false);
                    } catch (SQLException cleanup) {
                        ex.addSuppressed(cleanup);
                    }
                    throw ex;
                }
            } else {
                connection.rollback();
            }
            // Switching back to auto-commit can implicitly commit, so do so only after a
            // successful commit or rollback.
            connection.setAutoCommit(true);
        }
    }
}
