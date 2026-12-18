/***
<p>
    Licensed under MIT License Copyright (c) 2020-2026 Raja Kolli.
</p>
***/

package org.quickperf;

import java.lang.annotation.Annotation;
import java.util.Collection;
import org.quickperf.config.SpecifiableGlobalAnnotations;
import org.quickperf.sql.annotation.ExpectJdbcBatching;

/** Adapts the test JAR's policy for QuickPerf's directory based discovery. */
public final class SharedQuickPerfConfiguration implements SpecifiableGlobalAnnotations {

    @Override
    public Collection<Annotation> specifyAnnotationsAppliedOnEachTest() {
        // Conditional status updates and idempotency claims need immediate row counts.
        // Tests that exercise batched writes declare @ExpectJdbcBatching explicitly.
        return new QuickPerfConfiguration()
                .specifyAnnotationsAppliedOnEachTest().stream()
                        .filter(annotation ->
                                annotation.annotationType() != ExpectJdbcBatching.class)
                        .toList();
    }
}
