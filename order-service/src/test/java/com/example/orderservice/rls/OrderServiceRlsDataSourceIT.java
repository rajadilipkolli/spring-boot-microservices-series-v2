/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.rls;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Replicates the Kubernetes {@code app_runtime} RLS scenario using {@code TenantSqlSessionHelper}
 * wrapped around a non-superuser {@code DataSource} ({@code NOSUPERUSER NOBYPASSRLS}).
 */
class OrderServiceRlsDataSourceIT {

    @Test
    void tenantRlsDataSourceAppliesSetLocalForRetailTenantAndFailsClosedWithoutTenant()
            throws Exception {
        try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:19-alpine")) {
            postgres.start();

            try (Connection admin =
                            DriverManager.getConnection(
                                    postgres.getJdbcUrl(),
                                    postgres.getUsername(),
                                    postgres.getPassword());
                    Statement stmt = admin.createStatement()) {
                stmt.execute(
                        """
                        CREATE TABLE orders (
                            id bigint PRIMARY KEY,
                            tenant_id varchar(64) NOT NULL,
                            status varchar(32) NOT NULL
                        );
                        ALTER TABLE orders ENABLE ROW LEVEL SECURITY;
                        ALTER TABLE orders FORCE ROW LEVEL SECURITY;
                        CREATE POLICY tenant_isolation_orders ON orders
                            USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
                            WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));
                        CREATE ROLE app_runtime LOGIN PASSWORD 'runtime-pass' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
                        GRANT SELECT, INSERT, UPDATE, DELETE ON orders TO app_runtime;
                        """);
            }

            TenantProperties properties = new TenantProperties();
            properties.setEnabled(true);
            properties.setRlsEnabled(true);

            DataSource raw =
                    new DriverManagerDataSource(
                            postgres.getJdbcUrl(), "app_runtime", "runtime-pass");
            Method wrap =
                    Class.forName("com.example.common.multitenancy.data.TenantSqlSessionHelper")
                            .getDeclaredMethod("wrapDataSource", DataSource.class, Supplier.class);
            wrap.setAccessible(true);
            DataSource wrapped =
                    (DataSource) wrap.invoke(null, raw, (Supplier<?>) () -> properties);

            // 1. Inside TenantContext("retail") with autoCommit=false -> MUST succeed
            TenantContext.callWithTenant(
                    "retail",
                    () -> {
                        try (Connection conn = wrapped.getConnection()) {
                            conn.setAutoCommit(false);
                            try (PreparedStatement ps =
                                    conn.prepareStatement(
                                            "INSERT INTO orders (id, tenant_id, status) VALUES (?, ?, ?)")) {
                                ps.setLong(1, 101L);
                                ps.setString(2, "retail");
                                ps.setString(3, "NEW");
                                assertThat(ps.executeUpdate()).isEqualTo(1);
                            }
                            conn.commit();
                        }
                        return null;
                    });

            // 2. Without TenantContext -> MUST fail closed (RLS violation)
            try (Connection conn = wrapped.getConnection()) {
                conn.setAutoCommit(false);
                try (PreparedStatement ps =
                        conn.prepareStatement(
                                "INSERT INTO orders (id, tenant_id, status) VALUES (?, ?, ?)")) {
                    ps.setLong(1, 102L);
                    ps.setString(2, "retail");
                    ps.setString(3, "NEW");
                    assertThatThrownBy(ps::executeUpdate)
                            .isInstanceOf(SQLException.class)
                            .hasMessageContaining("row-level security policy");
                }
                conn.rollback();
            }

            // 3. Query as another tenant sees 0 rows from "retail"
            TenantContext.callWithTenant(
                    "other",
                    () -> {
                        try (Connection conn = wrapped.getConnection()) {
                            conn.setAutoCommit(false);
                            try (Statement stmt = conn.createStatement();
                                    ResultSet rs =
                                            stmt.executeQuery("SELECT count(*) FROM orders")) {
                                rs.next();
                                assertThat(rs.getInt(1)).isZero();
                            }
                            conn.rollback();
                        }
                        return null;
                    });
        }
    }
}
