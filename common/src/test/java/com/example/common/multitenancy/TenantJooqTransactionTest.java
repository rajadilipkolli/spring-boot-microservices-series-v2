/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.common.multitenancy.data.TenantDataAutoConfiguration;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import javax.sql.DataSource;
import org.jooq.DSLContext;
import org.jooq.ExecuteContext;
import org.jooq.ExecuteListener;
import org.jooq.impl.DefaultExecuteListenerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledInNativeImage;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jooq.autoconfigure.JooqAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DisabledInNativeImage
class TenantJooqTransactionTest {

    @Test
    void autoConfiguredJooqUsesTenantInSupportsAndPreservesOuterTransactions() {
        try (var postgres = new PostgreSQLContainer("postgres:19-alpine")) {
            postgres.start();
            var dataSource =
                    new DriverManagerDataSource(
                            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            var existingListener = new CountingListener();
            new ApplicationContextRunner()
                    .withConfiguration(
                            AutoConfigurations.of(
                                    JooqAutoConfiguration.class, TenantDataAutoConfiguration.class))
                    .withPropertyValues(
                            "app.multitenancy.rls-enabled=true", "spring.jooq.sql-dialect=POSTGRES")
                    .withBean(DataSource.class, () -> dataSource)
                    .withBean(
                            DefaultExecuteListenerProvider.class,
                            () -> new DefaultExecuteListenerProvider(existingListener))
                    .run(context -> {
                        var wrappedDataSource = context.getBean(DataSource.class);
                        var dsl = context.getBean(DSLContext.class);
                        var manager = new DataSourceTransactionManager(wrappedDataSource);
                        var supports = new TransactionTemplate(manager);
                        supports.setPropagationBehavior(TransactionDefinition.PROPAGATION_SUPPORTS);
                        supports.executeWithoutResult(status -> {
                            assertThat(status.isNewTransaction()).isFalse();
                            TenantContext.runWithTenant(
                                    "acme",
                                    () -> {
                                        assertThat(currentTenant(dsl)).isEqualTo("acme");
                                        assertThatThrownBy(() -> dsl.fetch("select 1 / 0"))
                                                .isInstanceOf(
                                                        DataIntegrityViolationException.class);
                                        assertThat(currentTenant(dsl)).isEqualTo("acme");
                                    });
                            assertThat(currentTenant(dsl)).isIn("", null);
                        });
                        assertThat(existingListener.executions).isEqualTo(4);

                        dsl.execute("create table tenant_test (tenant text)");
                        var outer = new TransactionTemplate(manager);
                        outer.executeWithoutResult(status -> {
                            TenantContext.runWithTenant(
                                    "acme",
                                    () ->
                                            dsl.execute(
                                                    "insert into tenant_test values (current_setting('app.current_tenant'))"));
                            assertThat(dsl.fetchValue("select tenant from tenant_test"))
                                    .isEqualTo("acme");
                            status.setRollbackOnly();
                        });
                        assertThat(dsl.fetchValue("select count(*) from tenant_test"))
                                .isEqualTo(0L);

                        // Verify plain JDBC (as used by JPA/Hibernate) receives SET LOCAL via
                        // wrapped DataSource
                        var wrappedTx = new TransactionTemplate(manager);
                        wrappedTx.executeWithoutResult(status -> {
                            Connection conn = DataSourceUtils.getConnection(wrappedDataSource);
                            TenantContext.runWithTenant(
                                    "jdbc-tenant",
                                    () -> {
                                        try (PreparedStatement ps =
                                                        conn.prepareStatement(
                                                                "select current_setting('app.current_tenant', true)");
                                                ResultSet rs = ps.executeQuery()) {
                                            assertThat(rs.next()).isTrue();
                                            assertThat(rs.getString(1)).isEqualTo("jdbc-tenant");
                                        } catch (Exception ex) {
                                            throw new RuntimeException(ex);
                                        }
                                    });
                            try (PreparedStatement ps =
                                            conn.prepareStatement(
                                                    "select current_setting('app.current_tenant', true)");
                                    ResultSet rs = ps.executeQuery()) {
                                assertThat(rs.next()).isTrue();
                                assertThat(rs.getString(1)).isEmpty();
                            } catch (Exception ex) {
                                throw new RuntimeException(ex);
                            }
                            status.setRollbackOnly();
                        });
                    });
        }
    }

    private static Object currentTenant(DSLContext dsl) {
        return dsl.fetchValue("select current_setting('app.current_tenant', true)");
    }

    private static class CountingListener implements ExecuteListener {
        private int executions;

        @Override
        public void executeStart(ExecuteContext ctx) {
            executions++;
        }
    }
}
