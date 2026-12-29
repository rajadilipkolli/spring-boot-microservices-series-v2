/***
 * <p>
 * Licensed under MIT License Copyright (c) 2023-2026 Raja Kolli.
 * </p>
 ***/

package io.github.rajadilipkolli.common.test;

import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.data.TenantDataAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.devtools.restart.RestartScope;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
@EnableConfigurationProperties(TenantProperties.class)
@ImportAutoConfiguration(TenantDataAutoConfiguration.class)
public class CommonPostgresqlContainersConfig {

    @ServiceConnection
    @Bean
    @RestartScope
    PostgreSQLContainer postgreSQLContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres").withTag("19-alpine"))
                .withReuse(true);
    }
}
