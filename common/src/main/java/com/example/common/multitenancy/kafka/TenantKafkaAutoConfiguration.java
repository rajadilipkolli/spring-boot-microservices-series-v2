/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.kafka;

import com.example.common.multitenancy.TenantProperties;
import org.apache.kafka.clients.producer.ProducerInterceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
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
}
