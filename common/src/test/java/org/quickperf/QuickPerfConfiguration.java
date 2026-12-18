/***
 * <p>
 * Licensed under MIT License Copyright (c) 2020-2026 Raja Kolli.
 * </p>
 ***/

package org.quickperf;

import static org.quickperf.sql.annotation.SqlAnnotationBuilder.disableLikeWithLeadingWildcard;
import static org.quickperf.sql.annotation.SqlAnnotationBuilder.expectJdbcBatching;
import static org.quickperf.sql.annotation.SqlAnnotationBuilder.expectMaxQueryExecutionTime;
import static org.quickperf.sql.annotation.SqlAnnotationBuilder.expectNoConnectionLeak;
import static org.quickperf.sql.annotation.SqlAnnotationBuilder.expectNoDuplicateSelects;
import static org.quickperf.sql.annotation.SqlAnnotationBuilder.expectNoInlinedParameters;
import static org.quickperf.sql.annotation.SqlAnnotationBuilder.expectNoNPlusOneSelects;
import static org.quickperf.sql.annotation.SqlAnnotationBuilder.expectNoStatements;

import java.lang.annotation.Annotation;
import java.util.Arrays;
import java.util.Collection;
import org.quickperf.config.SpecifiableGlobalAnnotations;

/** This class configures global annotations that is to say annotations applying on each test. */
public class QuickPerfConfiguration implements SpecifiableGlobalAnnotations {

    public Collection<Annotation> specifyAnnotationsAppliedOnEachTest() {

        return Arrays.asList(
                // Can reveal some N+1 selects
                // https://blog.jooq.org/2017/12/18/the-cost-of-jdbc-server-roundtrips/
                expectNoNPlusOneSelects(),
                // Sometimes, JDBC batching can be disabled:
                // https://abramsm.wordpress.com/2008/04/23/hibernate-batch-processing-why-you-may-not-be-using-it-even-if-you-think-you-are/
                // https://stackoverflow.com/questions/27697810/hibernate-disabled-insert-batching-when-using-an-identity-identifier
                expectJdbcBatching(),
                // https://use-the-index-luke.com/sql/where-clause/searching-for-ranges/like-performance-tuning
                disableLikeWithLeadingWildcard(),
                expectNoDuplicateSelects(),
                // Not relevant with an in-memory database used for testing purpose
                expectMaxQueryExecutionTime(30),
                expectNoStatements(),
                expectNoInlinedParameters(),
                expectNoConnectionLeak());
    }
}
