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
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Shared SQL session helpers for PostgreSQL Row-Level Security (RLS) using {@code SET LOCAL}. Both
 * the setting name and tenant identifier are strictly validated against safe character allow-lists
 * before constructing SQL.
 */
public final class TenantSqlSessionHelper {

    private static final Logger log = LoggerFactory.getLogger(TenantSqlSessionHelper.class);

    private static final Pattern SETTING_NAME_PATTERN =
            Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_.]{0,63}$");
    private static final String UNBOUND_TENANT_SENTINEL = "!unbound!";

    private TenantSqlSessionHelper() {}

    /**
     * Builds a PostgreSQL {@code SET LOCAL} statement for the given tenant and setting name.
     *
     * @param properties multitenancy configuration
     * @param tenantId tenant identifier
     * @return validated SQL statement
     */
    public static String buildSetLocalSql(TenantProperties properties, String tenantId) {
        String settingName = validateSettingName(properties.getRlsSettingName());
        TenantValidator.validate(tenantId, properties.getAllowedTenants());
        return "SET LOCAL " + settingName + " = '" + tenantId + "'";
    }

    /**
     * Builds a PostgreSQL {@code SET LOCAL} statement that sets the tenant session setting to a
     * fail-closed value when no tenant is bound. The sentinel cannot match a validated tenant ID.
     *
     * @param properties multitenancy configuration
     * @return validated SQL statement setting the sentinel value
     */
    public static String buildResetLocalSql(TenantProperties properties) {
        String settingName = validateSettingName(properties.getRlsSettingName());
        return "SET LOCAL " + settingName + " = '" + UNBOUND_TENANT_SENTINEL + "'";
    }

    private static String validateSettingName(String settingName) {
        if (!SETTING_NAME_PATTERN.matcher(settingName).matches()) {
            throw new TenantException("Invalid RLS setting name: " + settingName);
        }
        return settingName;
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

    /**
     * Wraps {@code dataSource} so PostgreSQL connections automatically apply {@code SET LOCAL} for
     * the active {@link TenantContext} (or set a fail-closed value when unbound) before statement
     * execution inside non-auto-commit transactions.
     *
     * @param dataSource target data source
     * @param propertiesSupplier lazy supplier for multitenancy properties
     * @return wrapped data source
     */
    static DataSource wrapDataSource(
            DataSource dataSource, Supplier<@Nullable TenantProperties> propertiesSupplier) {
        if (dataSource instanceof TenantRlsDataSource) {
            return dataSource;
        }
        return new TenantRlsDataSource(dataSource, propertiesSupplier);
    }

    private static void setLocal(Connection connection, String sql) throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute(sql);
        }
    }

    private static final class TenantRlsDataSource extends DelegatingDataSource {

        private final java.util.function.Supplier<@Nullable TenantProperties> propertiesSupplier;
        private volatile @Nullable Boolean postgresDatabase;

        private TenantRlsDataSource(
                DataSource delegate,
                java.util.function.Supplier<@Nullable TenantProperties> propertiesSupplier) {
            super(delegate);
            this.propertiesSupplier = propertiesSupplier;
        }

        @Override
        public Connection getConnection() throws SQLException {
            return wrapOrClose(super.getConnection());
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            return wrapOrClose(super.getConnection(username, password));
        }

        private Connection wrapOrClose(Connection connection) throws SQLException {
            try {
                return wrapIfApplicable(connection);
            } catch (SQLException | RuntimeException | Error failure) {
                try {
                    connection.close();
                } catch (SQLException | RuntimeException | Error closeFailure) {
                    suppressCleanupFailure(failure, closeFailure);
                }
                throw failure;
            }
        }

        private Connection wrapIfApplicable(Connection connection) throws SQLException {
            TenantProperties properties = propertiesSupplier.get();
            if (properties == null || !properties.isEnabled() || !properties.isRlsEnabled()) {
                log.debug(
                        "Not wrapping JDBC connection for RLS: properties={}, enabled={}, rlsEnabled={}",
                        properties != null,
                        properties != null && properties.isEnabled(),
                        properties != null && properties.isRlsEnabled());
                return connection;
            }
            if (!isPostgres(connection)) {
                log.debug("Not wrapping JDBC connection for RLS: database is not PostgreSQL");
                return connection;
            }
            return wrapConnection(connection, properties);
        }

        private boolean isPostgres(Connection connection) throws SQLException {
            Boolean cached = postgresDatabase;
            if (cached != null) {
                return cached;
            }
            boolean detected =
                    "PostgreSQL"
                            .equalsIgnoreCase(connection.getMetaData().getDatabaseProductName());
            postgresDatabase = detected;
            return detected;
        }

        private static Connection wrapConnection(Connection delegate, TenantProperties properties) {
            return (Connection)
                    Proxy.newProxyInstance(
                            Connection.class.getClassLoader(),
                            new Class<?>[] {Connection.class},
                            new TenantConnectionHandler(delegate, properties));
        }
    }

    private static final class TenantConnectionHandler
            implements java.lang.reflect.InvocationHandler {

        private final Connection delegate;
        private final TenantProperties properties;
        private @Nullable String lastAppliedTenant;
        private boolean applying;

        private TenantConnectionHandler(Connection delegate, TenantProperties properties) {
            this.delegate = delegate;
            this.properties = properties;
        }

        @Override
        public @Nullable Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args)
                throws Throwable {
            String name = method.getName();
            if ("equals".equals(name) && args != null && args.length == 1) {
                return proxy == args[0];
            }
            if ("hashCode".equals(name)) {
                return System.identityHashCode(proxy);
            }
            if ("toString".equals(name)) {
                return "TenantRlsConnectionProxy[" + delegate + "]";
            }
            if (!applying
                    && ("createStatement".equals(name)
                            || "prepareStatement".equals(name)
                            || "prepareCall".equals(name))) {
                applyCurrentTenantIfInTransaction();
            } else if ("commit".equals(name)
                    || "rollback".equals(name)
                    || "close".equals(name)
                    || "setAutoCommit".equals(name)) {
                lastAppliedTenant = null;
            }
            try {
                return method.invoke(delegate, args);
            } catch (InvocationTargetException ex) {
                throw ex.getCause();
            }
        }

        private void applyCurrentTenantIfInTransaction() throws SQLException {
            if (!properties.isEnabled() || !properties.isRlsEnabled() || delegate.getAutoCommit()) {
                log.debug(
                        "Skipping RLS SET LOCAL: enabled={}, rlsEnabled={}, autoCommit={}",
                        properties.isEnabled(),
                        properties.isRlsEnabled(),
                        delegate.getAutoCommit());
                return;
            }
            String desiredTenant = TenantContext.getTenantId().orElse("");
            if (Objects.equals(lastAppliedTenant, desiredTenant)) {
                return;
            }
            String sql =
                    desiredTenant.isEmpty()
                            ? buildResetLocalSql(properties)
                            : buildSetLocalSql(properties, desiredTenant);
            applying = true;
            try {
                log.debug("Applying RLS session setting: {}", sql);
                setLocal(delegate, sql);
                lastAppliedTenant = desiredTenant;
            } finally {
                applying = false;
            }
        }
    }

    private static void suppressCleanupFailure(Throwable failure, Throwable cleanupFailure) {
        if (failure != cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
    }

    record LocalTransaction(Connection connection) {

        void finish(boolean success) throws SQLException {
            Throwable failure = null;
            try {
                if (success) {
                    try {
                        connection.commit();
                    } catch (SQLException | RuntimeException | Error ex) {
                        try {
                            connection.rollback();
                        } catch (SQLException | RuntimeException | Error rollbackEx) {
                            suppressCleanupFailure(ex, rollbackEx);
                        }
                        throw ex;
                    }
                } else {
                    connection.rollback();
                }
            } catch (SQLException | RuntimeException | Error ex) {
                failure = ex;
                throw ex;
            } finally {
                // Switching back to auto-commit can implicitly commit, so do so only after a
                // commit or rollback attempt.
                try {
                    connection.setAutoCommit(true);
                } catch (SQLException | RuntimeException | Error restoreFailure) {
                    if (failure == null) {
                        throw restoreFailure;
                    }
                    suppressCleanupFailure(failure, restoreFailure);
                }
            }
        }
    }
}
