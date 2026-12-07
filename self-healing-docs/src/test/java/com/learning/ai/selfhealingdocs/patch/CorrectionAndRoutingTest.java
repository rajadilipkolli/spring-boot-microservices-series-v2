/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.patch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.model.ArtifactChange;
import com.learning.ai.selfhealingdocs.model.ArtifactChange.ChangeType;
import com.learning.ai.selfhealingdocs.model.GitDiffSnapshot.ChangeKind;
import com.learning.ai.selfhealingdocs.model.RepairDecision;
import com.learning.ai.selfhealingdocs.model.RepairDecision.ComplexityReason;
import com.learning.ai.selfhealingdocs.model.RepairDecision.DecisionOutcome;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate;
import com.learning.ai.selfhealingdocs.model.VerificationResult;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;

@ExtendWith(MockitoExtension.class)
class CorrectionAndRoutingTest {

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ChatClient.Builder genBuilder;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ChatClient genClient;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ChatClient.Builder valBuilder;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ChatClient valClient;

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private SelfHealingProperties properties;
    private RepairRouter router;

    private static final String SAMPLE_MD =
            """
            # Service

            ## Config

            Timeout `gateway.timeout` defaults to `5s`.
            Extra stable line 1.
            Extra stable line 2.
            Extra stable line 3.
            Extra stable line 4.
            """;

    @BeforeEach
    void setUp() {
        properties = new SelfHealingProperties();
        properties.setConfidenceThreshold(0.80);
        properties.setChangedLineRatioThreshold(0.50);

        when(genBuilder.build()).thenReturn(genClient);
        when(valBuilder.build()).thenReturn(valClient);

        CorrectionGenerator generator = new CorrectionGenerator(genBuilder, validator);
        CorrectionValidator corrValidator = new CorrectionValidator(valBuilder, validator);
        router =
                new RepairRouter(
                        properties,
                        generator,
                        new SectionPatcher(properties),
                        new StructuralValidator(),
                        corrValidator);
    }

    @Test
    void shouldAutoFixWhenApprovedNonComplexAndConfidenceMeetsThreshold() {
        when(genClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {
                          "edits": [
                            {"originalText": "`5s`", "replacementText": "`10s`", "reason": "Updated default"}
                          ],
                          "summary": "Update gateway.timeout default to 10s",
                          "removalWithoutReplacement": false,
                          "semanticOrUnitsMismatch": false
                        }
                        """);
        when(valClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {
                          "approved": true,
                          "confidence": 0.86,
                          "issues": [],
                          "introducesUnsupportedClaims": false
                        }
                        """);

        RepairDecision decision =
                router.routeSingle(
                        sampleCandidate("cand-1", "sec-1"),
                        staleVerification("cand-1", "sec-1", 0.92, false),
                        SAMPLE_MD,
                        false);

        assertThat(decision.outcome()).isEqualTo(DecisionOutcome.AUTO_FIX);
        assertThat(decision.finalConfidence()).isEqualTo(0.86);
        assertThat(decision.structuralValid()).isTrue();
        assertThat(decision.patchedFileContent()).contains("defaults to `10s`.");
    }

    @Test
    void shouldRouteComplexCasesAndErrorsToHumanReviewWithTodoMarkers() {
        // 1. Mermaid edit
        String mermaidMd =
                """
                ## Flow

                ```mermaid
                graph TD
                  A --> B
                ```
                Line A
                Line B
                Line C
                """;
        when(genClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {"edits":[{"originalText":"A --> B","replacementText":"A --> C","reason":"Update flow"}],"summary":"Mermaid update","removalWithoutReplacement":false,"semanticOrUnitsMismatch":false}
                        """);
        when(valClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {"approved":true,"confidence":0.95,"issues":[],"introducesUnsupportedClaims":false}
                        """);

        RepairDecision mermaidDecision =
                router.routeSingle(
                        sampleCandidate("cand-m", "sec-m"),
                        staleVerification("cand-m", "sec-m", 0.95, false),
                        mermaidMd,
                        false);
        assertThat(mermaidDecision.outcome()).isEqualTo(DecisionOutcome.HUMAN_REVIEW);
        assertThat(mermaidDecision.complexityReasons()).contains(ComplexityReason.MERMAID_EDIT);
        assertThat(mermaidDecision.todoCommentBlock()).contains("TODO(self-healing-docs):");

        // 2. Removal without replacement + units mismatch
        when(genClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {"edits":[{"originalText":"`5s`","replacementText":"","reason":"Remove stale value"}],"summary":"Removed","removalWithoutReplacement":true,"semanticOrUnitsMismatch":true}
                        """);
        RepairDecision removalUnits =
                router.routeSingle(
                        sampleCandidate("cand-r", "sec-1"),
                        staleVerification("cand-r", "sec-1", 0.95, false),
                        SAMPLE_MD,
                        true);
        assertThat(removalUnits.outcome()).isEqualTo(DecisionOutcome.HUMAN_REVIEW);
        assertThat(removalUnits.complexityReasons())
                .contains(
                        ComplexityReason.REMOVAL_WITHOUT_REPLACEMENT,
                        ComplexityReason.SEMANTIC_OR_UNITS_MISMATCH,
                        ComplexityReason.MULTIPLE_SECTIONS);

        // 3. Verifier error + validator malformed JSON -> error routing
        when(genClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {"edits":[{"originalText":"`5s`","replacementText":"`10s`","reason":"Update"}],"summary":"Update","removalWithoutReplacement":false,"semanticOrUnitsMismatch":false}
                        """);
        when(valClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn("{invalid-json");
        RepairDecision errorDecision =
                router.routeSingle(
                        sampleCandidate("cand-e", "sec-1"),
                        staleVerification("cand-e", "sec-1", 0.0, true),
                        SAMPLE_MD,
                        false);
        assertThat(errorDecision.outcome()).isEqualTo(DecisionOutcome.HUMAN_REVIEW);
        assertThat(errorDecision.complexityReasons())
                .contains(ComplexityReason.VERIFIER_OR_VALIDATOR_ERROR);

        // 4. Multiple stale sections for same artifact in routeAll
        when(valClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {"approved":true,"confidence":0.95,"issues":[],"introducesUnsupportedClaims":false}
                        """);
        var c1 = sampleCandidate("c1", "sec-1");
        var c2 = sampleCandidate("c2", "sec-2");
        List<RepairDecision> multi =
                router.routeAll(
                        List.of(c1, c2),
                        List.of(
                                staleVerification("c1", "sec-1", 0.95, false),
                                staleVerification("c2", "sec-2", 0.95, false)),
                        Map.of("README.md", SAMPLE_MD));
        assertThat(multi)
                .allSatisfy(d -> {
                    assertThat(d.outcome()).isEqualTo(DecisionOutcome.HUMAN_REVIEW);
                    assertThat(d.complexityReasons()).contains(ComplexityReason.MULTIPLE_SECTIONS);
                });
    }

    @Test
    void shouldSetConfidenceZeroOnStructuralFailure() {
        when(genClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {"edits":[{"originalText":"## Config","replacementText":"### Config","reason":"Break heading"}],"summary":"Heading changed","removalWithoutReplacement":false,"semanticOrUnitsMismatch":false}
                        """);
        when(valClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {"approved":true,"confidence":0.95,"issues":[],"introducesUnsupportedClaims":false}
                        """);

        RepairDecision decision =
                router.routeSingle(
                        sampleCandidate("cand-s", "sec-1"),
                        staleVerification("cand-s", "sec-1", 0.95, false),
                        SAMPLE_MD,
                        false);

        assertThat(decision.outcome()).isEqualTo(DecisionOutcome.HUMAN_REVIEW);
        assertThat(decision.structuralValid()).isFalse();
        assertThat(decision.finalConfidence()).isZero();
        assertThat(decision.complexityReasons()).contains(ComplexityReason.STRUCTURAL_FAILURE);
    }

    @Test
    void shouldRouteToHumanReviewWhenEditsContainNullOrInvalidTextEdit() {
        when(genClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {"edits":[null],"summary":"Null edit","removalWithoutReplacement":false,"semanticOrUnitsMismatch":false}
                        """);

        RepairDecision nullEditDecision =
                router.routeSingle(
                        sampleCandidate("cand-null-edit", "sec-1"),
                        staleVerification("cand-null-edit", "sec-1", 0.95, false),
                        SAMPLE_MD,
                        false);

        assertThat(nullEditDecision.outcome()).isEqualTo(DecisionOutcome.HUMAN_REVIEW);
        assertThat(nullEditDecision.complexityReasons())
                .contains(ComplexityReason.VERIFIER_OR_VALIDATOR_ERROR);
        assertThat(nullEditDecision.explanation()).contains("Generator output failed validation");

        when(genClient
                        .prompt()
                        .system(anyString())
                        .user(anyString())
                        .options(any(ChatOptions.Builder.class))
                        .call()
                        .content())
                .thenReturn(
                        """
                        {"edits":[{"originalText":"","replacementText":"10s","reason":"Update"}],"summary":"Invalid edit","removalWithoutReplacement":false,"semanticOrUnitsMismatch":false}
                        """);

        RepairDecision invalidEditDecision =
                router.routeSingle(
                        sampleCandidate("cand-invalid-edit", "sec-1"),
                        staleVerification("cand-invalid-edit", "sec-1", 0.95, false),
                        SAMPLE_MD,
                        false);

        assertThat(invalidEditDecision.outcome()).isEqualTo(DecisionOutcome.HUMAN_REVIEW);
        assertThat(invalidEditDecision.complexityReasons())
                .contains(ComplexityReason.VERIFIER_OR_VALIDATOR_ERROR);
        assertThat(invalidEditDecision.explanation())
                .contains("Generator output failed validation");
    }

    private static VerificationCandidate sampleCandidate(String candId, String sectionId) {
        ArtifactChange change =
                new ArtifactChange(
                        "config:key:gw:gateway.timeout",
                        null,
                        ChangeType.CONFIGURATION,
                        ChangeKind.MODIFIED,
                        "gw",
                        "application.yml",
                        "application.yml",
                        "timeout: 5s",
                        "timeout: 10s",
                        false,
                        null,
                        null,
                        null,
                        null);
        return new VerificationCandidate(
                candId,
                sectionId,
                "README.md",
                "Service > Config",
                3,
                9,
                "   3: ## Config",
                change,
                1.0,
                false,
                List.of("Exact match"),
                List.of(),
                220.0);
    }

    private static VerificationResult staleVerification(
            String candId, String sectionId, double conf, boolean error) {
        return new VerificationResult(
                candId,
                sectionId,
                true,
                conf,
                conf,
                List.of(),
                error ? "Verifier error" : "Default timeout changed from 5s to 10s",
                error,
                error);
    }
}
