/***
<p>
    Licensed under MIT License Copyright (c) 2023-2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.common;

import com.redis.testcontainers.RedisContainer;
import org.springframework.boot.devtools.restart.RestartScope;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class ContainersConfig {

    @Bean
    @ServiceConnection
    @RestartScope
    KafkaContainer kafkaContainer() {
        // Testcontainers copies the launcher after startup, so executing it can race the copy.
        return new KafkaContainer(DockerImageName.parse("apache/kafka-native").withTag("4.4.0"))
                .withStartupAttempts(2)
                .withReuse(true);
    }

    @Bean
    @ServiceConnection(name = "redis")
    @RestartScope
    RedisContainer redisContainer() {
        return new RedisContainer(DockerImageName.parse("redis").withTag("8.12.2-alpine"))
                .withStartupAttempts(2)
                .withReuse(true);
    }

    @Bean
    DynamicPropertyRegistrar kafkaProperties(KafkaContainer kafkaContainer) {
        return props ->
                props.add(
                        "spring.cloud.stream.kafka.binder.brokers",
                        kafkaContainer::getBootstrapServers);
    }
}
