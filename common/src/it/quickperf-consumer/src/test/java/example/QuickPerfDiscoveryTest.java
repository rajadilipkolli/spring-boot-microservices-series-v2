/***
 * <p>
 * Licensed under MIT License Copyright (c) 2020-2026 Raja Kolli.
 * </p>
 ***/

package example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.quickperf.AnnotationsExtractor;
import org.quickperf.QuickPerfConfiguration;
import org.quickperf.QuickPerfUserConfigClasses;
import org.quickperf.SharedQuickPerfConfiguration;
import org.quickperf.config.library.SetOfAnnotationConfigs;
import org.quickperf.sql.annotation.ExpectJdbcBatching;
import org.quickperf.sql.annotation.ExpectMaxQueryExecutionTime;
import org.quickperf.sql.config.library.SqlConfigLoader;

import java.lang.annotation.Annotation;
import java.util.Arrays;
import java.util.List;

class QuickPerfDiscoveryTest {

    @Test
    void extractsSharedPolicyThroughConsumerConfiguration() throws Exception {
        var discovered = Arrays.asList(QuickPerfUserConfigClasses.INSTANCE.findClasses());
        assertTrue(discovered.contains(SharedQuickPerfConfiguration.class));
        assertFalse(discovered.contains(QuickPerfConfiguration.class));

        var extractor = AnnotationsExtractor.INSTANCE;
        assertEquals(
                SharedQuickPerfConfiguration.class,
                extractor.classSpecifyingGlobalAnnotation().getClass());

        var method = getClass().getDeclaredMethod("withoutLocalPolicy");
        var configs = new SetOfAnnotationConfigs(new SqlConfigLoader().loadAnnotationConfigs());
        List<Annotation> annotations =
                Arrays.asList(extractor.extractAnnotationsFor(method, configs));
        assertTrue(annotations.stream().anyMatch(ExpectJdbcBatching.class::isInstance));
        var queryLimit =
                annotations.stream()
                        .filter(ExpectMaxQueryExecutionTime.class::isInstance)
                        .map(ExpectMaxQueryExecutionTime.class::cast)
                        .findFirst()
                        .orElseThrow();
        assertEquals(30, queryLimit.thresholdInMilliSeconds());
    }

    private void withoutLocalPolicy() {}
}
