/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.common;

import io.github.rajadilipkolli.common.test.ForegroundSqlTestConfiguration;
import java.sql.SQLException;
import java.util.List;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import net.ttddyy.dsproxy.support.ProxyDataSource;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import(ForegroundSqlTestConfiguration.class)
class PaymentSqlTestConfiguration {

    private static final Pattern SESSION_SQL =
            Pattern.compile(
                    "SET LOCAL (?:app\\.current_tenant = '[^']+'|(?:statement|lock)_timeout = [0-9]+|ROLE app_runtime)");

    // The published common test JAR records session setup alongside application statements.
    @Bean
    InitializingBean excludePaymentSessionSql(DataSource dataSource) throws SQLException {
        var chain = dataSource.unwrap(ProxyDataSource.class).getProxyConfig().getQueryListener();
        return () -> {
            var foregroundListeners = List.copyOf(chain.getListeners());
            chain.setListeners(
                    List.of(
                            new QueryExecutionListener() {
                                @Override
                                public void beforeQuery(
                                        ExecutionInfo execution, List<QueryInfo> queries) {}

                                @Override
                                public void afterQuery(
                                        ExecutionInfo execution, List<QueryInfo> queries) {
                                    // Session setup still executes; omit it from application SQL
                                    // budgets.
                                    var recorded =
                                            queries.stream()
                                                    .filter(query ->
                                                            !SESSION_SQL
                                                                    .matcher(query.getQuery())
                                                                    .matches())
                                                    .toList();
                                    if (!recorded.isEmpty()) {
                                        foregroundListeners.forEach(listener ->
                                                listener.afterQuery(execution, recorded));
                                    }
                                }
                            }));
        };
    }
}
