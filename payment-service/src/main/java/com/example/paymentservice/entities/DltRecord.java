/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.entities;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Domain model representing a persisted Kafka dead-letter topic record. */
public class DltRecord {

    private @Nullable Long id;
    private String originalTopic = "";
    private String dltTopic = "";
    private int originalPartition = -1;
    private long originalOffset = -1L;
    private @Nullable String tenantId;
    private @Nullable String messageKey;
    private @Nullable String payload;
    private @Nullable String exceptionClass;
    private @Nullable String exceptionMessage;
    private DltRecordStatus status = DltRecordStatus.PENDING;
    private int retryCount;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    public DltRecord() {}

    public @Nullable Long getId() {
        return id;
    }

    public void setId(@Nullable Long id) {
        this.id = id;
    }

    public String getOriginalTopic() {
        return originalTopic;
    }

    public void setOriginalTopic(String originalTopic) {
        this.originalTopic = originalTopic;
    }

    public String getDltTopic() {
        return dltTopic;
    }

    public void setDltTopic(String dltTopic) {
        this.dltTopic = dltTopic;
    }

    public int getOriginalPartition() {
        return originalPartition;
    }

    public void setOriginalPartition(int originalPartition) {
        this.originalPartition = originalPartition;
    }

    public long getOriginalOffset() {
        return originalOffset;
    }

    public void setOriginalOffset(long originalOffset) {
        this.originalOffset = originalOffset;
    }

    public @Nullable String getTenantId() {
        return tenantId;
    }

    public void setTenantId(@Nullable String tenantId) {
        this.tenantId = tenantId;
    }

    public @Nullable String getMessageKey() {
        return messageKey;
    }

    public void setMessageKey(@Nullable String messageKey) {
        this.messageKey = messageKey;
    }

    public @Nullable String getPayload() {
        return payload;
    }

    public void setPayload(@Nullable String payload) {
        this.payload = payload;
    }

    public @Nullable String getExceptionClass() {
        return exceptionClass;
    }

    public void setExceptionClass(@Nullable String exceptionClass) {
        this.exceptionClass = exceptionClass;
    }

    public @Nullable String getExceptionMessage() {
        return exceptionMessage;
    }

    public void setExceptionMessage(@Nullable String exceptionMessage) {
        this.exceptionMessage = exceptionMessage;
    }

    public DltRecordStatus getStatus() {
        return status;
    }

    public void setStatus(DltRecordStatus status) {
        this.status = status;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(int retryCount) {
        this.retryCount = retryCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
