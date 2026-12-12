/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.web;

import com.example.common.multitenancy.TenantProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.web.client.RestClient;
import org.springframework.web.filter.OncePerRequestFilter;

/** Auto-configuration for Servlet-based multitenancy filter and {@link RestClient} propagation. */
@AutoConfiguration(
        afterName = {
            "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
            "org.springframework.boot.security.oauth2.server.resource.autoconfigure.servlet.OAuth2ResourceServerAutoConfiguration",
            "org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientAutoConfiguration"
        })
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({OncePerRequestFilter.class, HttpServletRequest.class})
@ConditionalOnProperty(
        prefix = "app.multitenancy",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
@EnableConfigurationProperties(TenantProperties.class)
public class TenantWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    @Order(0)
    public TenantServletFilter tenantServletFilter(
            TenantProperties properties, ListableBeanFactory beans) {
        return new TenantServletFilter(properties, TenantJwtSupport.isServletJwtEnabled(beans));
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnClass(RestClient.class)
    public TenantRestClientInterceptor tenantRestClientInterceptor(TenantProperties properties) {
        return new TenantRestClientInterceptor(properties);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(RestClientCustomizer.class)
    static class ClientCustomizationConfiguration {

        @Bean
        RestClientCustomizer tenantRestClientCustomizer(TenantRestClientInterceptor component) {
            return builder -> builder.requestInterceptor(component);
        }
    }
}
