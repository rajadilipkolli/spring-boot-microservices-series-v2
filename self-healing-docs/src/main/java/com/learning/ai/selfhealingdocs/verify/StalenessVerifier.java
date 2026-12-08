/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.verify;

import com.learning.ai.selfhealingdocs.model.DeterministicMismatch;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import com.learning.ai.selfhealingdocs.model.VerificationResult.StalenessVerdict;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.List;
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
 * Verifies documentation staleness using Spring AI {@link ChatClient} and {@link
 * BeanOutputConverter} at temperature 0, validated with Jakarta Validation and calibrated against
 * deterministic hard evidence.
 */
@Service
public class StalenessVerifier {

    private static final Logger LOGGER = LoggerFactory.getLogger(StalenessVerifier.class);

    private static final String SYSTEM_PROMPT =
            """
            You are a strict technical documentation staleness verifier.
            Compare the old code, new code, deterministic hard evidence, and the numbered documentation section.
            Report stale=true only when the documentation contradicts or omits a documented contract changed in the new code.
            Respond strictly matching the requested schema.
            {format}
            """;

    private final Optional<ChatClient> chatClient;
    private final Validator validator;

    @Autowired
    public StalenessVerifier(
            ObjectProvider<ChatClient.Builder> chatClientBuilderProvider, Validator validator) {
        this.chatClient =
                Optional.ofNullable(chatClientBuilderProvider.getIfAvailable())
                        .map(ChatClient.Builder::build);
        this.validator = validator;
    }

    public StalenessVerifier(ChatClient.Builder chatClientBuilder, Validator validator) {
        this.chatClient = Optional.ofNullable(chatClientBuilder).map(ChatClient.Builder::build);
        this.validator = validator;
    }

    public VerificationResult verify(VerificationCandidate candidate) {
        if (chatClient.isEmpty()) {
            return errorResult(candidate, "ChatClient is not configured");
        }

        BeanOutputConverter<StalenessVerdict> converter =
                new BeanOutputConverter<>(StalenessVerdict.class);
        String systemPrompt = SYSTEM_PROMPT.replace("{format}", converter.getFormat());
        String userPrompt = buildUserPrompt(candidate);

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
            LOGGER.warn(
                    "StalenessVerifier LLM call failed for {}: {}",
                    candidate.candidateId(),
                    e.getMessage());
            return errorResult(candidate, "LLM call failed: " + e.getMessage());
        }

        if (rawResponse == null || rawResponse.isBlank()) {
            return errorResult(candidate, "LLM returned a blank response");
        }

        StalenessVerdict verdict;
        try {
            verdict = converter.convert(stripCodeFences(rawResponse));
        } catch (RuntimeException e) {
            LOGGER.warn(
                    "StalenessVerifier failed to parse JSON for {}: {}",
                    candidate.candidateId(),
                    e.getMessage());
            return errorResult(candidate, "Malformed verifier JSON: " + e.getMessage());
        }

        if (verdict == null) {
            return errorResult(candidate, "Parsed verifier verdict was null");
        }

        Set<ConstraintViolation<StalenessVerdict>> violations = validator.validate(verdict);
        if (!violations.isEmpty()) {
            String details =
                    violations.stream()
                            .map(v -> v.getPropertyPath() + " " + v.getMessage())
                            .collect(Collectors.joining("; "));
            return errorResult(candidate, "Verifier output failed validation: " + details);
        }

        boolean hasHardEvidence = !candidate.hardEvidence().isEmpty();
        double rawConfidence = verdict.confidence();
        double adjustedConfidence =
                calibrateConfidence(verdict.stale(), rawConfidence, hasHardEvidence);
        boolean conflictWithHardEvidence = hasHardEvidence && !verdict.stale();

        return new VerificationResult(
                candidate.candidateId(),
                candidate.sectionId(),
                verdict.stale() || conflictWithHardEvidence,
                rawConfidence,
                adjustedConfidence,
                verdict.locatedMismatches() == null ? List.of() : verdict.locatedMismatches(),
                verdict.explanation(),
                false,
                conflictWithHardEvidence);
    }

    private static double calibrateConfidence(
            boolean llmStale, double rawConfidence, boolean hasHardEvidence) {
        if (hasHardEvidence && llmStale) {
            return Math.min(1.0, Math.max(rawConfidence, 0.85));
        }
        if (hasHardEvidence) {
            return Math.min(rawConfidence, 0.50);
        }
        if (llmStale) {
            return Math.min(rawConfidence, 0.90);
        }
        return rawConfidence;
    }

    private static String buildUserPrompt(VerificationCandidate candidate) {
        String hardEvidenceText =
                candidate.hardEvidence().isEmpty()
                        ? "None"
                        : candidate.hardEvidence().stream()
                                .map(StalenessVerifier::formatMismatch)
                                .collect(Collectors.joining("\n"));
        return """
        Artifact: %s
        Change Type: %s (%s)
        Section: %s (%s, lines %d-%d)
        Link Confidence: %.2f (inferred=%s)

        Deterministic Hard Evidence:
        %s

        Old Code:
        ```
        %s
        ```

        New Code:
        ```
        %s
        ```

        Numbered Documentation Section:
        ```markdown
        %s
        ```
        """
                .formatted(
                        candidate.change().artifactId(),
                        candidate.change().changeType(),
                        candidate.change().changeKind(),
                        candidate.headingPath(),
                        candidate.sectionFilePath(),
                        candidate.sectionStartLine(),
                        candidate.sectionEndLine(),
                        candidate.linkConfidence(),
                        candidate.inferredLink(),
                        hardEvidenceText,
                        candidate.change().oldCode(),
                        candidate.change().newCode(),
                        candidate.numberedDocLines());
    }

    private static String formatMismatch(DeterministicMismatch mismatch) {
        return "- ["
                + mismatch.type()
                + "] line "
                + mismatch.docLine()
                + ": "
                + mismatch.description();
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

    private static VerificationResult errorResult(VerificationCandidate candidate, String reason) {
        return new VerificationResult(
                candidate.candidateId(),
                candidate.sectionId(),
                true,
                0.0,
                0.0,
                List.of(),
                reason,
                true,
                true);
    }
}
