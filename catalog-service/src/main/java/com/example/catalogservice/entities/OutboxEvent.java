/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.entities;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.annotation.Version;
import org.springframework.data.domain.Persistable;
import org.springframework.data.relational.core.mapping.Table;

@Table("outbox_events")
public class OutboxEvent implements Persistable<UUID> {

    @Id private UUID id;

    @Transient private boolean isNew = false;

    private String tenantId;

    private String aggregateType;

    private String aggregateId;

    private String eventType;

    private OutboxPayload payload;

    private OutboxEventStatus status;

    private OffsetDateTime createdAt;

    // Terminal processing time for PUBLISHED or FAILED events.
    private OffsetDateTime processedAt;

    private int retryCount;

    private String errorMessage;

    private OffsetDateTime lockedAt;

    @Version private Integer version;

    public OutboxEvent() {}

    public UUID getId() {
        return id;
    }

    public OutboxEvent setId(UUID id) {
        this.id = id;
        return this;
    }

    public String getTenantId() {
        return tenantId;
    }

    public OutboxEvent setTenantId(String tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public String getAggregateType() {
        return aggregateType;
    }

    public OutboxEvent setAggregateType(String aggregateType) {
        this.aggregateType = aggregateType;
        return this;
    }

    public String getAggregateId() {
        return aggregateId;
    }

    public OutboxEvent setAggregateId(String aggregateId) {
        this.aggregateId = aggregateId;
        return this;
    }

    public String getEventType() {
        return eventType;
    }

    public OutboxEvent setEventType(String eventType) {
        this.eventType = eventType;
        return this;
    }

    public OutboxPayload getPayload() {
        return payload;
    }

    public OutboxEvent setPayload(OutboxPayload payload) {
        this.payload = payload;
        return this;
    }

    public OutboxEventStatus getStatus() {
        return status;
    }

    public OutboxEvent setStatus(OutboxEventStatus status) {
        this.status = status;
        return this;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OutboxEvent setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    public OffsetDateTime getProcessedAt() {
        return processedAt;
    }

    public OutboxEvent setProcessedAt(OffsetDateTime processedAt) {
        this.processedAt = processedAt;
        return this;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public OutboxEvent setRetryCount(int retryCount) {
        this.retryCount = retryCount;
        return this;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public OutboxEvent setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
        return this;
    }

    public OffsetDateTime getLockedAt() {
        return lockedAt;
    }

    public OutboxEvent setLockedAt(OffsetDateTime lockedAt) {
        this.lockedAt = lockedAt;
        return this;
    }

    /** Returns the optimistic locking version, or null if it has not been assigned. */
    public Integer getVersion() {
        return version;
    }

    /**
     * Sets the optimistic locking version held by this instance.
     *
     * @param version the version to retain, or null to clear it
     * @return this instance
     */
    public OutboxEvent setVersion(Integer version) {
        this.version = version;
        return this;
    }

    @Override
    @Transient
    public boolean isNew() {
        return this.isNew || this.id == null;
    }

    public OutboxEvent setNew(boolean isNew) {
        this.isNew = isNew;
        return this;
    }
}
