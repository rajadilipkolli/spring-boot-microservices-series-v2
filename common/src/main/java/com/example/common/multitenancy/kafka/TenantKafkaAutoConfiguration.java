/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.kafka;

import com.example.common.multitenancy.TenantProperties;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerInterceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.kafka.autoconfigure.DefaultKafkaProducerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.kafka.core.KafkaTemplate;

/** Auto-configuration for Kafka tenant header propagation. */
@AutoConfiguration
@ConditionalOnClass({KafkaTemplate.class, ProducerInterceptor.class})
@ConditionalOnProperty(
        prefix = "app.multitenancy",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
@EnableConfigurationProperties(TenantProperties.class)
public class TenantKafkaAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public TenantKafkaProducerInterceptor tenantKafkaProducerInterceptor(
            TenantProperties properties) {
        return new TenantKafkaProducerInterceptor(properties);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(DefaultKafkaProducerFactoryCustomizer.class)
    static class KafkaBootConfiguration {

        @Bean
        @Order(Ordered.LOWEST_PRECEDENCE)
        DefaultKafkaProducerFactoryCustomizer tenantKafkaProducerFactoryCustomizer(
                TenantProperties properties) {
            return factory -> {
                String key = ProducerConfig.INTERCEPTOR_CLASSES_CONFIG;
                Object configured = factory.getConfigurationProperties().get(key);
                List<String> interceptors = new ArrayList<>();
                if (configured instanceof List<?> list) {
                    for (Object entry : list) {
                        interceptors.add(
                                entry instanceof Class<?> type ? type.getName() : entry.toString());
                    }
                } else if (configured instanceof String names && !names.isBlank()) {
                    interceptors.addAll(Arrays.asList(names.trim().split("\\s*,\\s*")));
                }

                String tenantInterceptor = TenantKafkaProducerInterceptor.class.getName();
                if (!interceptors.contains(tenantInterceptor)) {
                    interceptors.add(tenantInterceptor);
                }
                factory.updateConfigs(
                        Map.of(
                                key,
                                interceptors,
                                TenantKafkaProducerInterceptor.TENANT_PROPERTIES_CONFIG,
                                properties));
            };
        }
    }
}
