/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SelfHealingPropertiesTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void shouldAcceptConfidenceWithinZeroToOneRange() {
        SelfHealingProperties props = new SelfHealingProperties();
        props.setConfidenceThreshold(0.0);
        assertThat(validator.validate(props)).isEmpty();

        props.setConfidenceThreshold(1.0);
        assertThat(validator.validate(props)).isEmpty();
    }

    @Test
    void shouldRejectConfidenceOutsideZeroToOneRange() {
        SelfHealingProperties props = new SelfHealingProperties();
        props.setConfidenceThreshold(1.05);
        Set<ConstraintViolation<SelfHealingProperties>> high = validator.validate(props);
        assertThat(high).isNotEmpty();

        props.setConfidenceThreshold(-0.1);
        Set<ConstraintViolation<SelfHealingProperties>> low = validator.validate(props);
        assertThat(low).isNotEmpty();
    }
}
