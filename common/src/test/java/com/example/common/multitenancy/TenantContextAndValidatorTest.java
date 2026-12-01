/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import reactor.util.context.Context;

class TenantContextAndValidatorTest {

    @Test
    void shouldBindAndRestoreScopedValueAndMdc() {
        MDC.put(TenantContext.MDC_KEY, "outer");
        try {
            assertThat(TenantContext.getTenantId()).isEmpty();
            assertThatThrownBy(TenantContext::getRequiredTenantId)
                    .isInstanceOf(TenantException.class);

            String result =
                    TenantContext.callWithTenant(
                            "acme",
                            () -> {
                                assertThat(TenantContext.getTenantId()).contains("acme");
                                assertThat(TenantContext.getRequiredTenantId()).isEqualTo("acme");
                                assertThat(MDC.get(TenantContext.MDC_KEY)).isEqualTo("acme");
                                return "ok";
                            });

            assertThat(result).isEqualTo("ok");
            assertThat(TenantContext.getTenantId()).isEmpty();
            assertThat(MDC.get(TenantContext.MDC_KEY)).isEqualTo("outer");
        } finally {
            MDC.clear();
        }
    }

    @Test
    void shouldReadAndWriteReactorContext() {
        Context ctx = TenantContext.withReactorContext("tenant-1").apply(Context.empty());
        assertThat(TenantContext.getFromReactorContext(ctx)).contains("tenant-1");
        assertThat(TenantContext.getFromReactorContext(Context.empty())).isEmpty();
    }

    @Test
    void shouldValidateAndEnforceStrictAndAllowedTenants() {
        TenantProperties props = new TenantProperties();
        props.setStrict(false);
        props.setDefaultTenant("default-t");

        assertThat(TenantValidator.resolveAndValidate(null, props)).isEqualTo("default-t");
        assertThat(TenantValidator.resolveAndValidate("  tenant_a-1  ", props))
                .isEqualTo("tenant_a-1");

        props.setDefaultTenant(null);
        assertThat(TenantValidator.resolveAndValidate(" ", props)).isNull();

        props.setStrict(true);
        props.setDefaultTenant("default-t");
        assertThatThrownBy(() -> TenantValidator.resolveAndValidate(null, props))
                .isInstanceOf(TenantException.class);
        assertThatThrownBy(() -> TenantValidator.resolveAndValidate(" ", props))
                .isInstanceOf(TenantException.class);

        props.setAllowedTenants(Set.of("acme", "globex"));
        assertThat(TenantValidator.resolveAndValidate("acme", props)).isEqualTo("acme");
        assertThatThrownBy(() -> TenantValidator.resolveAndValidate("initech", props))
                .isInstanceOf(TenantException.class);

        assertThatThrownBy(() ->
                        TenantValidator.resolveAndValidate("acme'; DROP TABLE orders;--", props))
                .isInstanceOf(TenantException.class);
    }
}
