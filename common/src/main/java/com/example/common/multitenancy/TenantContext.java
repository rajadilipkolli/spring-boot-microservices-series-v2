/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy;

import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import reactor.util.context.Context;
import reactor.util.context.ContextView;

/**
 * Holds and propagates the active tenant identifier using Java 25 {@link ScopedValue} for
 * imperative/virtual-thread execution and Reactor {@link Context} keys for reactive pipelines.
 */
public final class TenantContext {

    public static final String MDC_KEY = "tenantId";
    public static final String REACTOR_CONTEXT_KEY = TenantContext.class.getName() + ".TENANT_ID";

    private static final ScopedValue<String> CURRENT_TENANT = ScopedValue.newInstance();

    private TenantContext() {}

    /**
     * Returns the current tenant identifier bound in {@link ScopedValue}, if present.
     *
     * @return optional tenant identifier
     */
    public static Optional<String> getTenantId() {
        return CURRENT_TENANT.isBound()
                ? Optional.ofNullable(CURRENT_TENANT.get())
                : Optional.empty();
    }

    /**
     * Returns the current tenant identifier or throws {@link TenantException} if none is bound.
     *
     * @return active tenant identifier
     */
    public static String getRequiredTenantId() {
        if (!CURRENT_TENANT.isBound()) {
            throw new TenantException("No tenant identifier is bound to the current context");
        }
        String tenantId = CURRENT_TENANT.get();
        if (tenantId == null || tenantId.isBlank()) {
            throw new TenantException("Bound tenant identifier is blank");
        }
        return tenantId;
    }

    /**
     * Executes {@code action} with {@code tenantId} bound to {@link ScopedValue} and SLF4J {@link
     * MDC}. Restores any previous MDC value on exit.
     *
     * @param tenantId validated tenant identifier
     * @param action action to run
     */
    public static void runWithTenant(String tenantId, Runnable action) {
        String previousMdc = MDC.get(MDC_KEY);
        MDC.put(MDC_KEY, tenantId);
        try {
            ScopedValue.where(CURRENT_TENANT, tenantId).run(action);
        } finally {
            restoreMdc(previousMdc);
        }
    }

    /**
     * Executes {@code op} with {@code tenantId} bound to {@link ScopedValue} and SLF4J {@link MDC},
     * returning its result.
     *
     * @param tenantId validated tenant identifier
     * @param op operation to call
     * @param <R> return type
     * @param <X> exception type
     * @return operation result
     * @throws X if {@code op} throws
     */
    public static <R, X extends Throwable> R callWithTenant(
            String tenantId, ScopedValue.CallableOp<R, X> op) throws X {
        String previousMdc = MDC.get(MDC_KEY);
        MDC.put(MDC_KEY, tenantId);
        try {
            return ScopedValue.where(CURRENT_TENANT, tenantId).call(op);
        } finally {
            restoreMdc(previousMdc);
        }
    }

    /**
     * Extracts the tenant identifier from a Reactor {@link ContextView}, if present.
     *
     * @param contextView reactive context view
     * @return optional tenant identifier
     */
    public static Optional<String> getFromReactorContext(ContextView contextView) {
        if (contextView == null || !contextView.hasKey(REACTOR_CONTEXT_KEY)) {
            return Optional.empty();
        }
        String value = contextView.get(REACTOR_CONTEXT_KEY);
        return (value == null || value.isBlank()) ? Optional.empty() : Optional.of(value);
    }

    /**
     * Returns a Reactor context writer function that stores {@code tenantId} under {@link
     * #REACTOR_CONTEXT_KEY}.
     *
     * @param tenantId validated tenant identifier
     * @return context mutator
     */
    public static Function<Context, Context> withReactorContext(String tenantId) {
        return context -> context.put(REACTOR_CONTEXT_KEY, tenantId);
    }

    private static void restoreMdc(@Nullable String previousMdc) {
        if (previousMdc == null) {
            MDC.remove(MDC_KEY);
        } else {
            MDC.put(MDC_KEY, previousMdc);
        }
    }
}
