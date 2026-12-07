/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs;

import com.learning.ai.selfhealingdocs.common.ContainersConfig;
import com.learning.ai.selfhealingdocs.common.SelfHealingDocsPgVectorContainer;
import org.springframework.boot.SpringApplication;

public class TestSelfHealingDocsApplication {

    public static void main(String[] args) {
        SpringApplication.from(SelfHealingDocsApplication::main)
                .with(ContainersConfig.class, SelfHealingDocsPgVectorContainer.class)
                .run(args);
    }
}
