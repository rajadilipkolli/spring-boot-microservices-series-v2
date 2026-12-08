/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.patch;

import com.learning.ai.selfhealingdocs.model.ValidationResult;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Independently validates patched documentation against fresh new code, original section, and
 * patched section context using a dedicated {@link ChatClient} prompt.
 */
@Service
public class CorrectionValidator {

    private static final Logger LOGGER = LoggerFactory.getLogger(CorrectionValidator.class);

    private static final String SYSTEM_PROMPT =
            """
            You are an independent technical documentation patch reviewer.
            Evaluate the patched documentation section against the new code and original section.
            Approve ONLY if the patched text accurately reflects the new code, preserves formatting,
            and introduces zero unsupported or speculative claims.
            {format}
            """;

    public record ValidationOutcome(ValidationResult result, boolean error, String errorMessage) {}

    private final Optional<ChatClient> chatClient;
    private final Validator validator;

    @Autowired
    public CorrectionValidator(
            ObjectProvider<ChatClient.Builder> chatClientBuilderProvider, Validator validator) {
        this.chatClient =
                Optional.ofNullable(chatClientBuilderProvider.getIfAvailable())
                        .map(ChatClient.Builder::build);
        this.validator = validator;
    }

    public CorrectionValidator(ChatClient.Builder chatClientBuilder, Validator validator) {
        this.chatClient = Optional.ofNullable(chatClientBuilder).map(ChatClient.Builder::build);
        this.validator = validator;
    }

    public ValidationOutcome validate(
            String newCode, String originalSection, String patchedSection) {
        if (chatClient.isEmpty()) {
            return new ValidationOutcome(null, true, "ChatClient is not configured");
        }

        BeanOutputConverter<ValidationResult> converter =
                new BeanOutputConverter<>(ValidationResult.class);
        String systemPrompt = SYSTEM_PROMPT.replace("{format}", converter.getFormat());
        String userPrompt =
                """
                New Code:
                ```
                %s
                ```

                Original Documentation Section:
                ```markdown
                %s
                ```

                Patched Documentation Section:
                ```markdown
                %s
                ```
                """
                        .formatted(newCode, originalSection, patchedSection);

        String rawResponse;
        try {
            rawResponse =
                    chatClient
                            .get()
                            .prompt()
                            .system(systemPrompt)
                            .user(userPrompt)
                            .options(
                                    OllamaChatOptions.builder()
                                            .temperature(0.0)
                                            .format("json")
                                            .numPredict(512)
                                            .keepAlive("10m"))
                            .call()
                            .content();
        } catch (RuntimeException e) {
            LOGGER.warn("CorrectionValidator LLM call failed: {}", e.getMessage());
            return new ValidationOutcome(null, true, "LLM call failed: " + e.getMessage());
        }

        if (rawResponse == null || rawResponse.isBlank()) {
            return new ValidationOutcome(null, true, "Validator returned blank response");
        }

        ValidationResult result;
        try {
            result = converter.convert(CorrectionGenerator.stripCodeFences(rawResponse));
        } catch (RuntimeException e) {
            LOGGER.warn("CorrectionValidator JSON parse failed: {}", e.getMessage());
            return new ValidationOutcome(null, true, "Malformed validator JSON: " + e.getMessage());
        }

        if (result == null) {
            return new ValidationOutcome(null, true, "Parsed validation result was null");
        }

        Set<ConstraintViolation<ValidationResult>> violations = validator.validate(result);
        if (!violations.isEmpty()) {
            String details =
                    violations.stream()
                            .map(v -> v.getPropertyPath() + " " + v.getMessage())
                            .collect(Collectors.joining("; "));
            return new ValidationOutcome(
                    null, true, "Validator output failed validation: " + details);
        }

        return new ValidationOutcome(result, false, null);
    }
}
