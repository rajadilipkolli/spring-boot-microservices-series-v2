/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.common;

import com.learning.ai.selfhealingdocs.SelfHealingDocsApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        classes = {
            SelfHealingDocsApplication.class,
            ContainersConfig.class,
            SelfHealingDocsPgVectorContainer.class
        },
        properties = {
            "self-healing.semantic-linking-enabled=true",
            "spring.ai.ollama.init.pull-model-strategy=WHEN_MISSING",
            "spring.ai.ollama.embedding.model=nomic-embed-text",
            "spring.ai.vectorstore.pgvector.initialize-schema=true"
        })
public abstract class AbstractIntegrationTest {}
