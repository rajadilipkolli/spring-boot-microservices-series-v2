/***
<p>
    Licensed under MIT License Copyright (c) 2022-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.config;

import com.example.orderservice.client.CatalogServiceProxy;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.boot.http.client.HttpComponentsClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.autoconfigure.ClientHttpRequestFactoryBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;
import org.springframework.web.service.registry.ImportHttpServices;

@Configuration(proxyBeanMethods = false)
@ImportHttpServices(group = "catalog", types = CatalogServiceProxy.class)
class HttpClientConfig {

    // Switched from the default JDK HttpClient to Apache HttpClient 5 (http_components) so
    // concurrent bursts reuse a bounded connection pool instead of opening parallel TCP connects
    // that can hit connect timeouts under single-node Kind CPU contention and trip the
    // catalog-service circuit breaker.
    private static final int MAX_TOTAL_CONNECTIONS = 20;
    private static final int MAX_CONNECTIONS_PER_ROUTE = 10;

    @Bean
    ClientHttpRequestFactoryBuilderCustomizer<HttpComponentsClientHttpRequestFactoryBuilder>
            httpComponentsPoolCustomizer() {
        return builder ->
                builder.withConnectionManagerCustomizer(pool -> {
                    pool.setMaxConnTotal(MAX_TOTAL_CONNECTIONS);
                    pool.setMaxConnPerRoute(MAX_CONNECTIONS_PER_ROUTE);
                });
    }

    @Bean
    RestClientHttpServiceGroupConfigurer groupConfigurer(
            ObservationRegistry observationRegistry, ApplicationProperties applicationProperties) {
        return groups ->
                groups.filterByName("catalog")
                        .forEachClient((group, builder) ->
                                builder.baseUrl(applicationProperties.catalogServiceUrl())
                                        .observationRegistry(observationRegistry));
    }
}
