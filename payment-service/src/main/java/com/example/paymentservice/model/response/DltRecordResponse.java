/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.model.response;

import com.example.paymentservice.entities.DltRecord;
import com.example.paymentservice.entities.DltRecordStatus;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** DTO representing a persisted dead-letter topic record returned by the admin API. */
public record DltRecordResponse(
        @Nullable Long id,
        String originalTopic,
        String dltTopic,
        int originalPartition,
        long originalOffset,
        @Nullable String tenantId,
        @Nullable String messageKey,
        @Nullable String payload,
        @Nullable String exceptionClass,
        @Nullable String exceptionMessage,
        DltRecordStatus status,
        int retryCount,
        Instant createdAt,
        Instant updatedAt) {

    public static DltRecordResponse from(DltRecord record) {
        return new DltRecordResponse(
                record.getId(),
                record.getOriginalTopic(),
                record.getDltTopic(),
                record.getOriginalPartition(),
                record.getOriginalOffset(),
                record.getTenantId(),
                record.getMessageKey(),
                record.getPayload(),
                record.getExceptionClass(),
                record.getExceptionMessage(),
                record.getStatus(),
                record.getRetryCount(),
                record.getCreatedAt(),
                record.getUpdatedAt());
    }
}
