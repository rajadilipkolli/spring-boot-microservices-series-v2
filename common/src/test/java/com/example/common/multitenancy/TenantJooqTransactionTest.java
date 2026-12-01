/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.common.multitenancy.data.TenantDataAutoConfiguration;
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
                        var dsl = context.getBean(DSLContext.class);
                        var manager = new DataSourceTransactionManager(dataSource);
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
