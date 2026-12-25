/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.repositories;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.name;
import static org.jooq.impl.DSL.table;

import com.example.paymentservice.entities.DltRecord;
import com.example.paymentservice.entities.DltRecordStatus;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** jOOQ implementation of {@link DltRecordRepository} for the {@code dlt_records} table. */
@Repository
public class DltRecordRepositoryImpl implements DltRecordRepository {

    private static final Table<Record> DLT_RECORDS = table(name("dlt_records"));
    private static final Field<Long> ID = field(name("id"), Long.class);
    private static final Field<String> ORIGINAL_TOPIC = field(name("original_topic"), String.class);
    private static final Field<String> DLT_TOPIC = field(name("dlt_topic"), String.class);
    private static final Field<Integer> ORIGINAL_PARTITION =
            field(name("original_partition"), Integer.class);
    private static final Field<Long> ORIGINAL_OFFSET = field(name("original_offset"), Long.class);
    private static final Field<String> TENANT_ID = field(name("tenant_id"), String.class);
    private static final Field<String> MESSAGE_KEY = field(name("message_key"), String.class);
    private static final Field<String> PAYLOAD = field(name("payload"), String.class);
    private static final Field<String> EXCEPTION_CLASS =
            field(name("exception_class"), String.class);
    private static final Field<String> EXCEPTION_MESSAGE =
            field(name("exception_message"), String.class);
    private static final Field<String> STATUS = field(name("status"), String.class);
    private static final Field<Integer> RETRY_COUNT = field(name("retry_count"), Integer.class);
    private static final Field<OffsetDateTime> CREATED_AT =
            field(name("created_at"), OffsetDateTime.class);
    private static final Field<OffsetDateTime> UPDATED_AT =
            field(name("updated_at"), OffsetDateTime.class);

    private final DSLContext dslContext;

    public DltRecordRepositoryImpl(DSLContext dslContext) {
        this.dslContext = dslContext;
    }

    @Override
    @Transactional
    public DltRecord save(DltRecord record) {
        OffsetDateTime createdAt = OffsetDateTime.ofInstant(record.getCreatedAt(), ZoneOffset.UTC);
        OffsetDateTime updatedAt = OffsetDateTime.ofInstant(record.getUpdatedAt(), ZoneOffset.UTC);

        if (record.getId() == null) {
            Record inserted =
                    dslContext
                            .insertInto(DLT_RECORDS)
                            .set(ORIGINAL_TOPIC, record.getOriginalTopic())
                            .set(DLT_TOPIC, record.getDltTopic())
                            .set(ORIGINAL_PARTITION, record.getOriginalPartition())
                            .set(ORIGINAL_OFFSET, record.getOriginalOffset())
                            .set(TENANT_ID, record.getTenantId())
                            .set(MESSAGE_KEY, record.getMessageKey())
                            .set(PAYLOAD, record.getPayload())
                            .set(EXCEPTION_CLASS, record.getExceptionClass())
                            .set(EXCEPTION_MESSAGE, record.getExceptionMessage())
                            .set(STATUS, record.getStatus().name())
                            .set(RETRY_COUNT, record.getRetryCount())
                            .set(CREATED_AT, createdAt)
                            .set(UPDATED_AT, updatedAt)
                            .returning(ID)
                            .fetchOne();
            if (inserted != null) {
                record.setId(inserted.get(ID));
            }
            return record;
        }

        dslContext
                .update(DLT_RECORDS)
                .set(ORIGINAL_TOPIC, record.getOriginalTopic())
                .set(DLT_TOPIC, record.getDltTopic())
                .set(ORIGINAL_PARTITION, record.getOriginalPartition())
                .set(ORIGINAL_OFFSET, record.getOriginalOffset())
                .set(MESSAGE_KEY, record.getMessageKey())
                .set(PAYLOAD, record.getPayload())
                .set(EXCEPTION_CLASS, record.getExceptionClass())
                .set(EXCEPTION_MESSAGE, record.getExceptionMessage())
                .set(STATUS, record.getStatus().name())
                .set(RETRY_COUNT, record.getRetryCount())
                .set(UPDATED_AT, updatedAt)
                .where(ID.eq(record.getId()))
                .execute();
        return record;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DltRecord> findById(Long id) {
        return dslContext
                .select(
                        ID,
                        ORIGINAL_TOPIC,
                        DLT_TOPIC,
                        ORIGINAL_PARTITION,
                        ORIGINAL_OFFSET,
                        TENANT_ID,
                        MESSAGE_KEY,
                        PAYLOAD,
                        EXCEPTION_CLASS,
                        EXCEPTION_MESSAGE,
                        STATUS,
                        RETRY_COUNT,
                        CREATED_AT,
                        UPDATED_AT)
                .from(DLT_RECORDS)
                .where(ID.eq(id))
                .fetchOptional(this::mapRecord);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DltRecord> findByStatusOrderByCreatedAtDesc(DltRecordStatus status) {
        return dslContext
                .select(
                        ID,
                        ORIGINAL_TOPIC,
                        DLT_TOPIC,
                        ORIGINAL_PARTITION,
                        ORIGINAL_OFFSET,
                        TENANT_ID,
                        MESSAGE_KEY,
                        PAYLOAD,
                        EXCEPTION_CLASS,
                        EXCEPTION_MESSAGE,
                        STATUS,
                        RETRY_COUNT,
                        CREATED_AT,
                        UPDATED_AT)
                .from(DLT_RECORDS)
                .where(STATUS.eq(status.name()))
                .orderBy(CREATED_AT.desc())
                .fetch(this::mapRecord);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DltRecord> findAllByOrderByCreatedAtDesc() {
        return dslContext
                .select(
                        ID,
                        ORIGINAL_TOPIC,
                        DLT_TOPIC,
                        ORIGINAL_PARTITION,
                        ORIGINAL_OFFSET,
                        TENANT_ID,
                        MESSAGE_KEY,
                        PAYLOAD,
                        EXCEPTION_CLASS,
                        EXCEPTION_MESSAGE,
                        STATUS,
                        RETRY_COUNT,
                        CREATED_AT,
                        UPDATED_AT)
                .from(DLT_RECORDS)
                .orderBy(CREATED_AT.desc())
                .fetch(this::mapRecord);
    }

    private DltRecord mapRecord(Record r) {
        DltRecord dlt = new DltRecord();
        dlt.setId(r.get(ID));
        String originalTopic = r.get(ORIGINAL_TOPIC);
        dlt.setOriginalTopic(originalTopic != null ? originalTopic : "");
        String dltTopic = r.get(DLT_TOPIC);
        dlt.setDltTopic(dltTopic != null ? dltTopic : "");
        Integer partition = r.get(ORIGINAL_PARTITION);
        dlt.setOriginalPartition(partition != null ? partition : -1);
        Long offset = r.get(ORIGINAL_OFFSET);
        dlt.setOriginalOffset(offset != null ? offset : -1L);
        dlt.setTenantId(r.get(TENANT_ID));
        dlt.setMessageKey(r.get(MESSAGE_KEY));
        dlt.setPayload(r.get(PAYLOAD));
        dlt.setExceptionClass(r.get(EXCEPTION_CLASS));
        dlt.setExceptionMessage(r.get(EXCEPTION_MESSAGE));
        String status = r.get(STATUS);
        dlt.setStatus(status != null ? DltRecordStatus.valueOf(status) : DltRecordStatus.PENDING);
        Integer retryCount = r.get(RETRY_COUNT);
        dlt.setRetryCount(retryCount != null ? retryCount : 0);
        OffsetDateTime createdAt = r.get(CREATED_AT);
        dlt.setCreatedAt(createdAt != null ? createdAt.toInstant() : Instant.now());
        OffsetDateTime updatedAt = r.get(UPDATED_AT);
        dlt.setUpdatedAt(updatedAt != null ? updatedAt.toInstant() : Instant.now());
        return dlt;
    }
}
