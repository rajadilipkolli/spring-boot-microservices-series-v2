/*** Licensed under MIT License Copyright (c) 2020-2026 Raja Kolli. ***/
package org.quickperf;

import java.lang.annotation.Annotation;
import java.util.Collection;
import java.util.Set;
import org.quickperf.config.SpecifiableGlobalAnnotations;
import org.quickperf.sql.annotation.ExpectJdbcBatching;
import org.quickperf.sql.annotation.ExpectNoDuplicateSelects;
import org.quickperf.sql.annotation.ExpectNoInlinedParameters;
import org.quickperf.sql.annotation.ExpectNoNPlusOneSelects;

/** Adapts the test JAR's policy for QuickPerf's directory based discovery. */
public final class SharedQuickPerfConfiguration implements SpecifiableGlobalAnnotations {

    private static final Set<Class<? extends Annotation>> OPT_IN_CHECKS =
            Set.of(
                    ExpectJdbcBatching.class,
                    ExpectNoDuplicateSelects.class,
                    // QuickPerf misreads bound PostgreSQL INSERTs with RETURNING or ON CONFLICT.
                    ExpectNoInlinedParameters.class,
                    ExpectNoNPlusOneSelects.class);

    @Override
    public Collection<Annotation> specifyAnnotationsAppliedOnEachTest() {
        // Payment workflows use immediate writes and intentionally reread rows across steps.
        // Controller tests set an explicit statement budget for each scenario.
        return new QuickPerfConfiguration()
                .specifyAnnotationsAppliedOnEachTest().stream()
                        .filter(annotation -> !OPT_IN_CHECKS.contains(annotation.annotationType()))
                        .toList();
    }
}
