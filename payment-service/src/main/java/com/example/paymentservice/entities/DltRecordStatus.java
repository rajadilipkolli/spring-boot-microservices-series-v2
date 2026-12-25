/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.entities;

/** Lifecycle status for persisted dead-letter topic records. */
public enum DltRecordStatus {
    PENDING,
    REPLAYED,
    QUARANTINED
}
