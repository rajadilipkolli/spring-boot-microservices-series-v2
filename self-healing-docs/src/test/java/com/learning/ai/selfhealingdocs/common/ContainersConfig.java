/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.BindMode;
import org.testcontainers.ollama.OllamaContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class ContainersConfig {

    @Bean
    @ServiceConnection
    OllamaContainer ollamaContainer() throws IOException {
        Path ollamaCache = Path.of(System.getProperty("user.home"), ".ollama");
        Files.createDirectories(ollamaCache);
        return new OllamaContainer(DockerImageName.parse("ollama/ollama"))
                .withFileSystemBind(
                        ollamaCache.toAbsolutePath().toString(),
                        "/root/.ollama",
                        BindMode.READ_WRITE)
                .withReuse(true);
    }
}
