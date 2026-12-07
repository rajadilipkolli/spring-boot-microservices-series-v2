/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.common;

import com.learning.ai.selfhealingdocs.SelfHealingDocsApplication;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.junit.jupiter.Testcontainers;

@ExtendWith(AbstractIntegrationTest.OllamaApiKeyCondition.class)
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
public abstract class AbstractIntegrationTest {

    static class OllamaApiKeyCondition implements ExecutionCondition {
        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
            String key = System.getenv("OLLAMA_API_KEY");
            return key == null || key.isBlank()
                    ? ConditionEvaluationResult.disabled("OLLAMA_API_KEY is not set")
                    : ConditionEvaluationResult.enabled("OLLAMA_API_KEY is set");
        }
    }
}
