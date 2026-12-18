/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package io.github.rajadilipkolli.common.test;

import java.util.List;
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
                                    if (TestThreads.isCurrentThreadMarked()) {
                                        recorders.forEach(recorder ->
                                                recorder.afterQuery(execution, queries));
                                    }
                                }
                            }));
            return proxy;
        }
    }
}
