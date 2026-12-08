/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.learning.ai.selfhealingdocs.cli.PipelineService.AnalysisRunResult;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.github.GitHubPublisher.PublishResult;
import com.learning.ai.selfhealingdocs.model.MappingDocument;
import com.learning.ai.selfhealingdocs.model.VerificationCandidate.CandidateRankingResult;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.context.ConfigurableApplicationContext;

class ActionRunnerTest {

    @Test
    void shouldExitZeroOnSuccessAndOneOnRuntimeFailure() throws IOException {
        ConfigurableApplicationContext ctx = mock(ConfigurableApplicationContext.class);
        PipelineService pipeline = mock(PipelineService.class);
        SelfHealingProperties props = new SelfHealingProperties();

        var mapping =
                new MappingDocument(
                        "1.0.0",
                        "2026-12-07T18:00:00Z",
                        "base",
                        "head",
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of());
        when(pipeline.runFullPipeline())
                .thenReturn(
                        new AnalysisRunResult(
                                mapping,
                                List.of(),
                                new CandidateRankingResult(List.of(), List.of()),
                                List.of(),
                                List.of(),
                                new PublishResult(true, false, "", false, "test"),
                                Path.of("target/report.md")));

        AtomicInteger exitCode = new AtomicInteger(-1);
        ActionRunner okRunner = new ActionRunner(ctx, props, pipeline, exitCode::set);
        okRunner.run(new DefaultApplicationArguments());
        assertThat(exitCode.get()).isZero();

        when(pipeline.runFullPipeline()).thenThrow(new IOException("boom"));
        AtomicInteger failCode = new AtomicInteger(-1);
        ActionRunner failRunner = new ActionRunner(ctx, props, pipeline, failCode::set);
        failRunner.run(new DefaultApplicationArguments());
        assertThat(failCode.get()).isEqualTo(1);
    }
}
