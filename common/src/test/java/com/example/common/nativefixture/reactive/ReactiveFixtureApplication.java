/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.common.nativefixture.reactive;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ImportRuntimeHints;

@SpringBootApplication
@ImportRuntimeHints(ReactiveFixtureHints.class)
public class ReactiveFixtureApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReactiveFixtureApplication.class, args);
    }
}
