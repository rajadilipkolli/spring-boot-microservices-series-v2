/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.web;

import com.example.common.multitenancy.TenantProperties;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webclient.WebClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.WebFilter;

/**
 * Auto-configuration for reactive WebFlux multitenancy filter and {@link WebClient} propagation.
 */
@AutoConfiguration(
        afterName = {
            "org.springframework.boot.security.autoconfigure.reactive.ReactiveSecurityAutoConfiguration",
            "org.springframework.boot.security.oauth2.server.resource.autoconfigure.reactive.ReactiveOAuth2ResourceServerAutoConfiguration",
            "org.springframework.boot.security.oauth2.server.resource.autoconfigure.web.reactive.ReactiveOAuth2ResourceServerWebSecurityAutoConfiguration"
        })
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnClass(WebFilter.class)
@ConditionalOnProperty(
        prefix = "app.multitenancy",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
@EnableConfigurationProperties(TenantProperties.class)
public class TenantReactiveWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public TenantWebFilter tenantWebFilter(TenantProperties properties, ListableBeanFactory beans) {
        return new TenantWebFilter(properties, TenantJwtSupport.isReactiveJwtEnabled(beans));
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnClass(WebClient.class)
    public TenantWebClientFilter tenantWebClientFilter(TenantProperties properties) {
        return new TenantWebClientFilter(properties);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(WebClientCustomizer.class)
    static class ClientCustomizationConfiguration {

        @Bean
        WebClientCustomizer tenantWebClientCustomizer(TenantWebClientFilter component) {
            return builder -> builder.filter(component);
        }
    }
}
