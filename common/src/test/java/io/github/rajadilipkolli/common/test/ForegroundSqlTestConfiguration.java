/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package io.github.rajadilipkolli.common.test;

import java.util.List;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import org.jspecify.annotations.NonNull;
import org.quickperf.perfrecording.TestThreads;
import org.quickperf.sql.config.QuickPerfSqlDataSourceBuilder;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.PriorityOrdered;

@TestConfiguration(proxyBeanMethods = false)
public class ForegroundSqlTestConfiguration {

    private static final Pattern SESSION_SQL =
            Pattern.compile(
                    "SET LOCAL (?:app\\.current_tenant = '[^']+'|(?:statement|lock)_timeout = [0-9]+|ROLE app_runtime)");

    @Bean
    static BeanPostProcessor foregroundQuickPerfDataSource() {
        return new ForegroundQuickPerfDataSourceBeanPostProcessor();
    }

    private static final class ForegroundQuickPerfDataSourceBeanPostProcessor
            implements BeanPostProcessor, PriorityOrdered {

        @Override
        public int getOrder() {
            return Ordered.LOWEST_PRECEDENCE;
        }

        @Override
        public Object postProcessAfterInitialization(
                @NonNull Object bean, @NonNull String beanName) {
            if (!(bean instanceof DataSource dataSource)) {
                return bean;
            }
            var proxy = QuickPerfSqlDataSourceBuilder.aDataSourceBuilder().buildProxy(dataSource);
            var chain = proxy.getProxyConfig().getQueryListener();
            var recorders = List.copyOf(chain.getListeners());
            // JobRunr, Kafka and Awaitility issue SQL independently of the test thread.
            // Their outcomes are covered by functional assertions, outside the SQL budgets.
            chain.setListeners(
                    List.of(
                            new QueryExecutionListener() {
                                @Override
                                public void beforeQuery(
                                        ExecutionInfo execution, List<QueryInfo> queries) {}

                                @Override
                                public void afterQuery(
                                        ExecutionInfo execution, List<QueryInfo> queries) {
                                    if (!TestThreads.isCurrentThreadMarked()) {
                                        return;
                                    }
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
                                        recorders.forEach(recorder ->
                                                recorder.afterQuery(execution, recorded));
                                    }
                                }
                            }));
            return proxy;
        }
    }
}
