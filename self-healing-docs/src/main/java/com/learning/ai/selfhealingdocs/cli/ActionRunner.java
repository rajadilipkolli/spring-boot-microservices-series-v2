/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.cli;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import java.util.function.IntConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Profile-gated CLI runner executing the self-healing pipeline in deterministic order. */
@Component
@Profile("action")
public class ActionRunner implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(ActionRunner.class);

    private final ConfigurableApplicationContext applicationContext;
    private final SelfHealingProperties properties;
    private final PipelineService pipelineService;
    private final IntConsumer exitHandler;

    @Autowired
    public ActionRunner(
            ConfigurableApplicationContext applicationContext,
            SelfHealingProperties properties,
            PipelineService pipelineService) {
        this(applicationContext, properties, pipelineService, System::exit);
    }

    ActionRunner(
            ConfigurableApplicationContext applicationContext,
            SelfHealingProperties properties,
            PipelineService pipelineService,
            IntConsumer exitHandler) {
        this.applicationContext = applicationContext;
        this.properties = properties;
        this.pipelineService = pipelineService;
        this.exitHandler = exitHandler;
    }

    @Override
    public void run(ApplicationArguments args) {
        int status = execute();
        int exitCode = SpringApplication.exit(applicationContext, () -> status);
        exitHandler.accept(exitCode);
    }

    int execute() {
        try {
            LOGGER.info("Starting self-healing-docs in mode={}", properties.getMode());
            var result = pipelineService.runFullPipeline();
            var mapping = result.mapping();
            var publish = result.publishResult();
            LOGGER.info(
                    "Completed analysis: artifacts={}, configProperties={}, sections={}, links={}, changes={}, selectedCandidates={}, verifications={}, decisions={}, diagnostics={}, skippedByGuard={}, correctionPrUrl={}, commentUpdated={}, guardReason={}",
                    mapping.artifacts().size(),
                    mapping.configProperties().size(),
                    mapping.sections().size(),
                    mapping.links().size(),
                    result.changes().size(),
                    result.ranking().selected().size(),
                    result.verifications().size(),
                    result.decisions().size(),
                    mapping.diagnostics().size(),
                    publish != null && publish.skippedByGuard(),
                    publish != null ? publish.correctionPrUrl() : "",
                    publish != null && publish.commentUpdated(),
                    publish != null ? publish.guardReason() : "");
            return 0;
        } catch (Exception e) {
            LOGGER.error("Self-healing-docs failed with runtime error", e);
            return 1;
        }
    }
}
