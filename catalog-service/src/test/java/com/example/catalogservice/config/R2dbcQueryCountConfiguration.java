/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.config;

import io.r2dbc.proxy.ProxyConnectionFactory;
import io.r2dbc.proxy.core.QueryExecutionInfo;
import io.r2dbc.proxy.core.QueryInfo;
import io.r2dbc.proxy.listener.ProxyExecutionListener;
import io.r2dbc.spi.ConnectionFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Test configuration that wraps the {@link ConnectionFactory} bean with {@code r2dbc-proxy} to
 * count executed SQL statements via {@link QueryCounter}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class R2dbcQueryCountConfiguration {

    @Bean
    public QueryCounter queryCounter() {
        return new QueryCounter();
    }

    @Bean
    public BeanPostProcessor r2dbcQueryCountPostProcessor(QueryCounter queryCounter) {
        return new QueryCountBeanPostProcessor(queryCounter);
    }

    static final class QueryCountBeanPostProcessor implements BeanPostProcessor {

        private final QueryCounter queryCounter;

        QueryCountBeanPostProcessor(QueryCounter queryCounter) {
            this.queryCounter = queryCounter;
        }

        @Override
        public Object postProcessAfterInitialization(Object bean, String beanName)
                throws BeansException {
            if (bean instanceof ConnectionFactory connectionFactory) {
                return ProxyConnectionFactory.builder(connectionFactory)
                        .listener(new CountingProxyExecutionListener(queryCounter))
                        .build();
            }
            return bean;
        }
    }

    private static final class CountingProxyExecutionListener implements ProxyExecutionListener {

        private final QueryCounter queryCounter;

        CountingProxyExecutionListener(QueryCounter queryCounter) {
            this.queryCounter = queryCounter;
        }

        @Override
        public void beforeQuery(QueryExecutionInfo execInfo) {
            for (QueryInfo queryInfo : execInfo.getQueries()) {
                queryCounter.record(queryInfo.getQuery());
            }
        }
    }
}
