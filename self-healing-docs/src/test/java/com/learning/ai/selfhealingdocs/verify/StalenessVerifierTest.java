/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.verify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.learning.ai.selfhealingdocs.model.ArtifactChange;
import com.learning.ai.selfhealingdocs.model.ArtifactChange.ChangeType;
import com.learning.ai.selfhealingdocs.model.DeterministicMismatch;
import com.learning.ai.selfhealingdocs.model.DeterministicMismatch.MismatchType;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.ollama.api.OllamaChatOptions;

@ExtendWith(MockitoExtension.class)
class StalenessVerifierTest {

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ChatClient.Builder chatClientBuilder;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ChatClient chatClient;

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private StalenessVerifier verifier;

    @BeforeEach
    void setUp() {
        when(chatClientBuilder.build()).thenReturn(chatClient);
        verifier = new StalenessVerifier(chatClientBuilder, validator);
    }

    @Test
    void shouldHandleValidResponseAndBoostWithHardEvidence() {
        String json =
                """
                {
                  "stale": true,
                  "confidence": 0.78,
                  "locatedMismatches": [
                    {"location": "line 10", "issue": "Old path", "expected": "/v2", "actual": "/v1"}
                  ],
                  "explanation": "Endpoint path updated from /v1 to /v2."
                }
                """;
        var optionsCaptor = ArgumentCaptor.forClass(ChatOptions.Builder.class);
        when(chatClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(optionsCaptor.capture())
                        .call()
                        .content())
                .thenReturn(json);

        VerificationResult result = verifier.verify(sampleCandidate(true));

        OllamaChatOptions capturedOptions = (OllamaChatOptions) optionsCaptor.getValue().build();
        assertThat(capturedOptions.getFormat()).isEqualTo("json");
        assertThat(capturedOptions.getNumPredict()).isEqualTo(512);
        assertThat(capturedOptions.getKeepAlive()).isEqualTo("10m");
        assertThat(result.error()).isFalse();
        assertThat(result.stale()).isTrue();
        assertThat(result.adjustedConfidence()).isEqualTo(0.85);
        assertThat(result.routeToHumanReview()).isFalse();
    }

    @Test
    void shouldHandleMarkdownFencedResponse() {
        String fenced =
                """
                ```json
                {
                  "stale": true,
                  "confidence": 0.82,
                  "locatedMismatches": [],
                  "explanation": "Default page-size changed."
                }
                ```
                """;
        when(chatClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(fenced);

        VerificationResult result = verifier.verify(sampleCandidate(false));

        assertThat(result.error()).isFalse();
        assertThat(result.stale()).isTrue();
        assertThat(result.adjustedConfidence()).isEqualTo(0.82);
    }

    @Test
    void shouldRouteToHumanReviewOnMalformedBlankInvalidOrException() {
        when(chatClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn("{broken-json");
        VerificationResult malformed = verifier.verify(sampleCandidate(false));
        assertThat(malformed.error()).isTrue();
        assertThat(malformed.routeToHumanReview()).isTrue();

        when(chatClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn("   ");
        VerificationResult blank = verifier.verify(sampleCandidate(false));
        assertThat(blank.error()).isTrue();
        assertThat(blank.routeToHumanReview()).isTrue();

        when(chatClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        "{\"stale\":true,\"confidence\":1.5,\"locatedMismatches\":[],\"explanation\":\"\"}");
        VerificationResult invalid = verifier.verify(sampleCandidate(false));
        assertThat(invalid.error()).isTrue();
        assertThat(invalid.routeToHumanReview()).isTrue();

        when(chatClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn("{\"stale\":true,\"confidence\":0.8}");
        VerificationResult missingField = verifier.verify(sampleCandidate(false));
        assertThat(missingField.error()).isTrue();
        assertThat(missingField.routeToHumanReview()).isTrue();

        when(chatClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        "{\"stale\":true,\"confidence\":0.8,\"locatedMismatches\":[null],\"explanation\":\"stale\"}");
        VerificationResult nullMismatchEntry = verifier.verify(sampleCandidate(false));
        assertThat(nullMismatchEntry.error()).isTrue();
        assertThat(nullMismatchEntry.routeToHumanReview()).isTrue();
        assertThat(nullMismatchEntry.explanation()).contains("Verifier output failed validation");

        when(chatClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        "{\"stale\":true,\"confidence\":0.8,\"locatedMismatches\":[{\"location\":\"\",\"issue\":\"drift\"}],\"explanation\":\"stale\"}");
        VerificationResult blankMismatchLocation = verifier.verify(sampleCandidate(false));
        assertThat(blankMismatchLocation.error()).isTrue();
        assertThat(blankMismatchLocation.routeToHumanReview()).isTrue();
        assertThat(blankMismatchLocation.explanation())
                .contains("Verifier output failed validation");

        when(chatClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenThrow(new RuntimeException("connection refused"));
        VerificationResult failed = verifier.verify(sampleCandidate(false));
        assertThat(failed.error()).isTrue();
        assertThat(failed.routeToHumanReview()).isTrue();
    }

    private static VerificationCandidate sampleCandidate(boolean withHardEvidence) {
        ArtifactChange change =
                new ArtifactChange(
                        "api:endpoint:svc:GET:/v2",
                        null,
                        ChangeType.API,
                        ChangeKind.MODIFIED,
                        "svc",
                        "C.java",
                        "C.java",
                        "@GetMapping(\"/v1\")",
                        "@GetMapping(\"/v2\")",
                        false,
                        null,
                        null,
                        null,
                        null);
        List<DeterministicMismatch> evidence =
                withHardEvidence
                        ? List.of(
                                new DeterministicMismatch(
                                        MismatchType.ENDPOINT_DRIFT,
                                        change.artifactId(),
                                        "sec-1",
                                        10,
                                        "Endpoint changed",
                                        "/v2",
                                        "/v1"))
                        : List.of();
        return new VerificationCandidate(
                "cand-1",
                "sec-1",
                "README.md",
                "Endpoints",
                10,
                12,
                "  10: `/v1`",
                change,
                1.0,
                false,
                List.of("Exact match"),
                evidence,
                320.0);
    }
}
