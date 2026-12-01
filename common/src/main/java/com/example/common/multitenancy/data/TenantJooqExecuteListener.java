/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.data;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.data.TenantSqlSessionHelper.LocalTransaction;
import java.sql.Connection;
import java.sql.SQLException;
import org.jooq.ExecuteContext;
import org.jooq.ExecuteListener;
import org.jooq.exception.DataAccessException;

/**
 * jOOQ {@link ExecuteListener} that applies the PostgreSQL {@code SET LOCAL} tenant session
 * variable before executing statements when RLS is enabled.
 */
public class TenantJooqExecuteListener implements ExecuteListener {

    private final TenantProperties properties;

    public TenantJooqExecuteListener(TenantProperties properties) {
        this.properties = properties;
    }

    @Override
    public void executeStart(ExecuteContext ctx) {
        if (!properties.isRlsEnabled() || TenantContext.getTenantId().isEmpty()) {
            return;
        }
        Connection connection = ctx.connection();
        if (connection == null) {
            throw new DataAccessException("Tenant RLS requires a JDBC connection");
        }
        try {
            LocalTransaction transaction =
                    TenantSqlSessionHelper.beginStatement(connection, properties);
            if (transaction != null) {
                ctx.data(LocalTransaction.class, transaction);
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Failed to set PostgreSQL tenant session variable", ex);
        }
    }

    @Override
    public void executeEnd(ExecuteContext ctx) {
        if (ctx.resultSet() == null) {
            finish(ctx, ctx.sqlException() == null);
        }
    }

    @Override
    public void fetchEnd(ExecuteContext ctx) {
        finish(ctx, ctx.exception() == null);
    }

    @Override
    public void exception(ExecuteContext ctx) {
        try {
            finish(ctx, false);
        } catch (DataAccessException cleanup) {
            ctx.exception().addSuppressed(cleanup);
        }
    }

    private static void finish(ExecuteContext ctx, boolean success) {
        if (ctx.data().remove(LocalTransaction.class) instanceof LocalTransaction transaction) {
            try {
                transaction.finish(success);
            } catch (SQLException ex) {
                throw new DataAccessException("Failed to finish PostgreSQL tenant transaction", ex);
            }
        }
    }
}
