/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.patch;

import com.learning.ai.selfhealingdocs.model.CorrectionProposal;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import com.learning.ai.selfhealingdocs.model.VerificationResult.LocatedMismatch;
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
 * Generates minimal span-scoped {@link CorrectionProposal} edits using {@link ChatClient} and
 * {@link BeanOutputConverter}, never rewriting whole sections or files.
 */
@Service
public class CorrectionGenerator {

    private static final Logger LOGGER = LoggerFactory.getLogger(CorrectionGenerator.class);

    private static final String SYSTEM_PROMPT =
            """
            You are a surgical technical documentation repair generator.
            Return ONLY minimal edit operations (originalText, replacementText, reason) to fix verified staleness.
            Rules:
            - Do NOT rewrite entire sections or files.
            - Each originalText MUST appear verbatim and uniquely in the provided documentation section.
            - Preserve existing headings, Markdown tables, fence languages, lists, and valid wording.
            - Set removalWithoutReplacement=true if fixing the drift requires deleting documented items without a replacement.
            - Set semanticOrUnitsMismatch=true if the drift involves units (e.g. ms vs s), formulas, or behavioral semantics.
            {format}
            """;

    public record GenerationOutcome(
            CorrectionProposal proposal, boolean error, String errorMessage) {}

    private final Optional<ChatClient> chatClient;
    private final Validator validator;

    @Autowired
    public CorrectionGenerator(
            ObjectProvider<ChatClient.Builder> chatClientBuilderProvider, Validator validator) {
        this.chatClient =
                Optional.ofNullable(chatClientBuilderProvider.getIfAvailable())
                        .map(ChatClient.Builder::build);
        this.validator = validator;
    }

    public CorrectionGenerator(ChatClient.Builder chatClientBuilder, Validator validator) {
        this.chatClient = Optional.ofNullable(chatClientBuilder).map(ChatClient.Builder::build);
        this.validator = validator;
    }

    public GenerationOutcome generate(
            VerificationCandidate candidate, VerificationResult verification) {
        if (chatClient.isEmpty()) {
            return new GenerationOutcome(null, true, "ChatClient is not configured");
        }

        BeanOutputConverter<CorrectionProposal> converter =
                new BeanOutputConverter<>(CorrectionProposal.class);
        String systemPrompt = SYSTEM_PROMPT.replace("{format}", converter.getFormat());
        String userPrompt = buildUserPrompt(candidate, verification);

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
                                            .numPredict(1024)
                                            .keepAlive("10m"))
                            .call()
                            .content();
        } catch (RuntimeException e) {
            LOGGER.warn(
                    "CorrectionGenerator LLM call failed for {}: {}",
                    candidate.candidateId(),
                    e.getMessage());
            return new GenerationOutcome(null, true, "LLM call failed: " + e.getMessage());
        }

        if (rawResponse == null || rawResponse.isBlank()) {
            return new GenerationOutcome(null, true, "Generator returned blank response");
        }

        CorrectionProposal proposal;
        try {
            proposal = converter.convert(stripCodeFences(rawResponse));
        } catch (RuntimeException e) {
            LOGGER.warn(
                    "CorrectionGenerator JSON parse failed for {}: {}",
                    candidate.candidateId(),
                    e.getMessage());
            return new GenerationOutcome(null, true, "Malformed generator JSON: " + e.getMessage());
        }

        if (proposal == null) {
            return new GenerationOutcome(null, true, "Parsed correction proposal was null");
        }

        Set<ConstraintViolation<CorrectionProposal>> violations = validator.validate(proposal);
        if (!violations.isEmpty()) {
            String details =
                    violations.stream()
                            .map(v -> v.getPropertyPath() + " " + v.getMessage())
                            .collect(Collectors.joining("; "));
            return new GenerationOutcome(
                    null, true, "Generator output failed validation: " + details);
        }

        return new GenerationOutcome(proposal, false, null);
    }

    private static String buildUserPrompt(
            VerificationCandidate candidate, VerificationResult verification) {
        String mismatches =
                verification.locatedMismatches().isEmpty()
                        ? verification.explanation()
                        : verification.locatedMismatches().stream()
                                .map(CorrectionGenerator::formatLocated)
                                .collect(Collectors.joining("\n"));
        return """
        Section: %s (%s, lines %d-%d)
        Explanation: %s

        Located Mismatches:
        %s

        New Code:
        ```
        %s
        ```

        Numbered Stale Documentation Section:
        ```markdown
        %s
        ```
        """
                .formatted(
                        candidate.headingPath(),
                        candidate.sectionFilePath(),
                        candidate.sectionStartLine(),
                        candidate.sectionEndLine(),
                        verification.explanation(),
                        mismatches,
                        candidate.change().newCode(),
                        candidate.numberedDocLines());
    }

    private static String formatLocated(LocatedMismatch m) {
        return "- [" + m.location() + "] " + m.issue() + " (expected: " + m.expected() + ")";
    }

    static String stripCodeFences(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline >= 0) {
                trimmed = trimmed.substring(firstNewline + 1);
            }
            int lastFence = trimmed.lastIndexOf("```");
            if (lastFence >= 0) {
                trimmed = trimmed.substring(0, lastFence);
            }
        }
        return trimmed.trim();
    }
}
