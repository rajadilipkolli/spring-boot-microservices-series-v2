/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy;

/** Exception thrown when a tenant identifier is missing, invalid, or not permitted. */
public class TenantException extends RuntimeException {

    /**
     * Creates a new {@link TenantException}.
     *
     * @param message detail message
     */
    public TenantException(String message) {
        super(message);
    }
}
