/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.data;

import com.example.common.multitenancy.TenantProperties;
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
    public void start(ExecuteContext ctx) {
        if (!properties.isRlsEnabled()) {
            return;
        }
        Connection connection = ctx.connection();
        if (connection == null) {
            return;
        }
        try {
            TenantSqlSessionHelper.applyJdbcTenant(connection, properties);
        } catch (SQLException ex) {
            throw new DataAccessException("Failed to set PostgreSQL tenant session variable", ex);
        }
    }
}
