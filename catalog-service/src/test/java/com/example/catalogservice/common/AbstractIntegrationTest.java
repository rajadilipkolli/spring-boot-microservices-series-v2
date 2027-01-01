/*
 * Licensed under the MIT License.
 * Copyright (c) 2021-2026 Raja Kolli.
 */

package com.example.catalogservice.common;

import static com.example.catalogservice.utils.AppConstants.PROFILE_TEST;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import com.example.catalogservice.config.QueryCounter;
import com.example.catalogservice.config.R2dbcQueryCountConfiguration;
import com.example.catalogservice.config.TestKafkaListenerConfig;
import com.example.catalogservice.config.TestWebClientConfig;
import com.example.catalogservice.repositories.OutboxEventRepository;
import com.example.catalogservice.repositories.ProductRepository;
import com.example.catalogservice.services.OutboxPublisherService;
import com.example.catalogservice.services.ProductService;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.data.redis.connection.ReactiveRedisConnectionFactory;
import org.springframework.data.redis.core.ReactiveRedisOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

@ActiveProfiles({PROFILE_TEST})
@SpringBootTest(
        webEnvironment = RANDOM_PORT,
        properties = {"spring.cloud.config.enabled=false"},
        classes = {
            SQLContainerConfig.class,
            TestKafkaListenerConfig.class,
            ContainersConfig.class,
            TestWebClientConfig.class,
            R2dbcQueryCountConfiguration.class
        })
@AutoConfigureWebTestClient
@AutoConfigureMetrics
public abstract class AbstractIntegrationTest {

    private static final AtomicLong CACHE_TEST_GENERATION = new AtomicLong();

    @Autowired protected WebTestClient webTestClient;

    @Autowired protected CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired protected JsonMapper jsonMapper;

    @Autowired protected ProductRepository productRepository;

    @Autowired protected ProductService productService;

    @Autowired protected TestKafkaListenerConfig testKafkaListenerConfig;

    @Autowired protected OutboxPublisherService outboxPublisher;

    @Autowired protected OutboxEventRepository outboxEventRepository;

    @Autowired protected ReactiveRedisOperations<String, Object> redisOps;

    @Autowired protected ReactiveStringRedisTemplate generationRedis;

    @Autowired protected ReactiveRedisConnectionFactory redisConnectionFactory;

    @Autowired protected QueryCounter queryCounter;

    protected Mono<Boolean> seedCacheGeneration() {
        // Leave room for the mutations in each test before allocating the next generation.
        return generationRedis
                .opsForValue()
                .set(
                        "catalog:product:cache:generation",
                        Long.toString(CACHE_TEST_GENERATION.addAndGet(100_000)));
    }
}
