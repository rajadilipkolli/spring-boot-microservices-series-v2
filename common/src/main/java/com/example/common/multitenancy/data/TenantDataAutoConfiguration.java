/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.data;

import com.example.common.multitenancy.TenantProperties;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.jooq.ExecuteListener;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(ExecuteListener.class)
    static class JooqConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public TenantJooqExecuteListener tenantJooqExecuteListener(TenantProperties properties) {
            return new TenantJooqExecuteListener(properties);
        }
    }
}
