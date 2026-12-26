/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.data;

import com.example.common.multitenancy.TenantProperties;
import javax.sql.DataSource;
import org.hibernate.cfg.MultiTenancySettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.jooq.ExecuteListener;
import org.jooq.ExecuteListenerProvider;
import org.jooq.impl.DefaultExecuteListenerProvider;
import org.jspecify.annotations.NonNull;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/** Auto-configuration for JPA/Hibernate and jOOQ multitenancy integration. */
@AutoConfiguration
@ConditionalOnProperty(
        prefix = "app.multitenancy",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
@EnableConfigurationProperties(TenantProperties.class)
public class TenantDataAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(CurrentTenantIdentifierResolver.class)
    static class HibernateConfiguration {

        @Bean
        @ConditionalOnMissingBean(CurrentTenantIdentifierResolver.class)
        public TenantCurrentIdentifierResolver tenantCurrentIdentifierResolver(
                TenantProperties properties) {
            return new TenantCurrentIdentifierResolver(properties);
        }

        @Configuration(proxyBeanMethods = false)
        @ConditionalOnClass(HibernatePropertiesCustomizer.class)
        static class HibernateBootConfiguration {

            @Bean
            HibernatePropertiesCustomizer tenantIdentifierResolverCustomizer(
                    CurrentTenantIdentifierResolver<?> resolver) {
                return settings ->
                        settings.putIfAbsent(
                                MultiTenancySettings.MULTI_TENANT_IDENTIFIER_RESOLVER, resolver);
            }
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(ExecuteListener.class)
    static class JooqConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public TenantJooqExecuteListener tenantJooqExecuteListener(TenantProperties properties) {
            return new TenantJooqExecuteListener(properties);
        }

        @Bean
        ExecuteListenerProvider tenantExecuteListenerProvider(TenantJooqExecuteListener listener) {
            return new DefaultExecuteListenerProvider(listener);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({DataSource.class, DelegatingDataSource.class})
    static final class JdbcConfiguration {

        private JdbcConfiguration() {}

        @Bean
        static BeanPostProcessor tenantDataSourceBeanPostProcessor(
                ObjectProvider<TenantProperties> propertiesProvider) {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(
                        @NonNull Object bean, @NonNull String beanName) {
                    if (bean instanceof DataSource dataSource) {
                        LoggerFactory.getLogger(TenantDataAutoConfiguration.class)
                                .debug(
                                        "Wrapping DataSource bean '{}' ({}) for PostgreSQL RLS",
                                        beanName,
                                        dataSource.getClass().getName());
                        return TenantSqlSessionHelper.wrapDataSource(
                                dataSource, propertiesProvider::getIfAvailable);
                    }
                    return bean;
                }
            };
        }
    }
}
