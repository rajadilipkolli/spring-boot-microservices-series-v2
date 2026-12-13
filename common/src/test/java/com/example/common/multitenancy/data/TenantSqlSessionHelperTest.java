/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import javax.sql.DataSource;
import org.jooq.ExecuteContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledInNativeImage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisabledInNativeImage
class TenantSqlSessionHelperTest {

    @Test
    void resetSqlUsesNonTenantSentinelToFailClosed() {
        assertThat(TenantSqlSessionHelper.buildResetLocalSql(rlsProperties()))
                .isEqualTo("SET LOCAL app.current_tenant = '!unbound!'");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void closesConnectionWhenWrapperInitializationFails(boolean withCredentials)
            throws SQLException {
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        var wrappingFailure = new SQLException("metadata unavailable");
        var closeFailure = new SQLException("close failed");
        when(source.getConnection()).thenReturn(connection);
        when(source.getConnection("user", "password")).thenReturn(connection);
        when(connection.getMetaData()).thenThrow(wrappingFailure);
        doThrow(closeFailure).when(connection).close();
        var wrapped = TenantSqlSessionHelper.wrapDataSource(source, this::rlsProperties);

        Throwable thrown =
                catchThrowable(() -> {
                    if (withCredentials) {
                        wrapped.getConnection("user", "password");
                    } else {
                        wrapped.getConnection();
                    }
                });

        verify(connection).close();
        assertThat(thrown).isSameAs(wrappingFailure);
        assertThat(thrown.getSuppressed()).containsExactly(closeFailure);
    }

    @Test
    void reappliesTenantSettingAfterAutoCommitEndsTheTransaction() throws SQLException {
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        var metadata = mock(DatabaseMetaData.class);
        var statement = mock(Statement.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(connection.createStatement()).thenReturn(statement);
        var wrapped = TenantSqlSessionHelper.wrapDataSource(source, this::rlsProperties);

        TenantContext.callWithTenant(
                "acme",
                () -> {
                    try (var jdbc = wrapped.getConnection()) {
                        jdbc.prepareStatement("select 1");
                        jdbc.prepareStatement("select 2");
                        verify(statement).execute("SET LOCAL app.current_tenant = 'acme'");
                        jdbc.setAutoCommit(true);
                        jdbc.setAutoCommit(false);
                        jdbc.prepareStatement("select 3");
                        verify(statement, times(2))
                                .execute("SET LOCAL app.current_tenant = 'acme'");
                    }
                    return null;
                });
    }

    @Test
    void listenerKeepsCommitFailurePrimaryWhenRollbackAndRestorationFail() throws SQLException {
        var connection = mock(Connection.class);
        var commitFailure = new SQLException("commit failed");
        var rollbackFailure = new SQLException("rollback failed");
        var restoreFailure = new SQLException("restore failed");
        doThrow(commitFailure).when(connection).commit();
        doThrow(rollbackFailure).when(connection).rollback();
        doThrow(restoreFailure).when(connection).setAutoCommit(true);
        var ctx = mock(ExecuteContext.class);
        var data = new HashMap<>();
        data.put(
                TenantSqlSessionHelper.LocalTransaction.class,
                new TenantSqlSessionHelper.LocalTransaction(connection));
        when(ctx.data()).thenReturn(data);
        var listener = new TenantJooqExecuteListener(rlsProperties());

        Throwable thrown = catchThrowable(() -> listener.executeEnd(ctx));

        assertThat(thrown).hasCause(commitFailure);
        assertThat(commitFailure.getSuppressed()).containsExactly(rollbackFailure, restoreFailure);
    }

    private TenantProperties rlsProperties() {
        var properties = new TenantProperties();
        properties.setRlsEnabled(true);
        return properties;
    }
}
