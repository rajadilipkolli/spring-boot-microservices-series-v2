/***
 * <p>
 * Licensed under MIT License Copyright (c) 2020-2026 Raja Kolli.
 * </p>
 ***/

package org.quickperf;

import org.quickperf.config.SpecifiableGlobalAnnotations;

import java.lang.annotation.Annotation;
import java.util.Collection;

/** Adapts the test JAR's policy for QuickPerf's directory based discovery. */
public final class SharedQuickPerfConfiguration implements SpecifiableGlobalAnnotations {

    @Override
    public Collection<Annotation> specifyAnnotationsAppliedOnEachTest() {
        return new QuickPerfConfiguration().specifyAnnotationsAppliedOnEachTest();
    }
}
