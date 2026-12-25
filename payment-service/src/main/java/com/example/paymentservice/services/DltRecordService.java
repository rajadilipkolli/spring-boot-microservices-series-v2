/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.services;

import com.example.common.kafka.dlt.DltRecordPayload;
import com.example.common.kafka.dlt.DltReprocessor;
import com.example.common.multitenancy.TenantProperties;
import com.example.paymentservice.config.ApplicationProperties;
import com.example.paymentservice.entities.DltRecord;
import com.example.paymentservice.entities.DltRecordStatus;
import com.example.paymentservice.repositories.DltRecordRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Service for persisting, inspecting, replaying, and quarantining dead-letter topic records. */
@Service
public class DltRecordService implements DltReprocessor {

    private static final Logger log = LoggerFactory.getLogger(DltRecordService.class);

    private final DltRecordRepository dltRecordRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    private final TenantProperties tenantProperties;
    private final ApplicationProperties properties;

    public DltRecordService(
            DltRecordRepository dltRecordRepository,
            KafkaTemplate<String, String> kafkaTemplate,
            TenantProperties tenantProperties,
            ApplicationProperties properties) {
        this.tenantProperties = tenantProperties;
        this.properties = properties;
        this.dltRecordRepository = dltRecordRepository;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Transactional
    public DltRecord saveDltRecord(
            String originalTopic,
            String dltTopic,
            int originalPartition,
            long originalOffset,
            @Nullable String messageKey,
            @Nullable String payload,
            @Nullable String exceptionClass,
            @Nullable String exceptionMessage,
            @Nullable String tenantId) {
        DltRecord record = new DltRecord();
        record.setOriginalTopic(originalTopic);
        record.setDltTopic(dltTopic);
        record.setOriginalPartition(originalPartition);
        record.setOriginalOffset(originalOffset);
        record.setTenantId(tenantId);
        record.setMessageKey(messageKey);
        record.setPayload(payload);
        record.setExceptionClass(exceptionClass);
        record.setExceptionMessage(exceptionMessage);
        record.setStatus(DltRecordStatus.PENDING);
        record.setRetryCount(0);
        Instant now = Instant.now();
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        return dltRecordRepository.save(record);
    }

    @Transactional(readOnly = true)
    public List<DltRecord> findRecords(@Nullable DltRecordStatus status) {
        if (status != null) {
            return dltRecordRepository.findByStatusOrderByCreatedAtDesc(status);
        }
        return dltRecordRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public Optional<DltRecord> findById(Long id) {
        return dltRecordRepository.findById(id);
    }

    @Transactional
    public Optional<DltRecord> replay(Long id) {
        return dltRecordRepository
                .findById(id)
                .map(record -> {
                    String payload = record.getPayload() != null ? record.getPayload() : "";
                    ProducerRecord<String, String> message =
                            new ProducerRecord<>(
                                    record.getOriginalTopic(), record.getMessageKey(), payload);
                    String tenant = record.getTenantId();
                    // A null-valued header prevents the interceptor from inserting the operator's
                    // tenant.
                    message.headers()
                            .add(
                                    tenantProperties.getHeaderName(),
                                    tenant == null
                                            ? null
                                            : tenant.getBytes(StandardCharsets.UTF_8));
                    try {
                        kafkaTemplate
                                .send(message)
                                .get(
                                        properties.getOutbox().getSendTimeout().toMillis(),
                                        TimeUnit.MILLISECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(
                                "Interrupted replaying DLT record " + id, ex);
                    } catch (ExecutionException | TimeoutException ex) {
                        throw new IllegalStateException(
                                "Publication not confirmed for DLT record " + id, ex);
                    }
                    record.setStatus(DltRecordStatus.REPLAYED);
                    record.setRetryCount(record.getRetryCount() + 1);
                    record.setUpdatedAt(Instant.now());
                    log.info(
                            "Replayed DLT record id={} to topic={}",
                            record.getId(),
                            record.getOriginalTopic());
                    return dltRecordRepository.save(record);
                });
    }

    @Transactional
    public Optional<DltRecord> quarantine(Long id) {
        return dltRecordRepository
                .findById(id)
                .map(record -> {
                    record.setStatus(DltRecordStatus.QUARANTINED);
                    record.setUpdatedAt(Instant.now());
                    log.info("Quarantined DLT record id={}", record.getId());
                    return dltRecordRepository.save(record);
                });
    }

    @Override
    public CompletableFuture<Void> reprocess(DltRecordPayload payload) {
        if (payload.originalTopic() == null || payload.originalTopic().isBlank()) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("originalTopic must not be blank for replay"));
        }
        String body = payload.payload() != null ? payload.payload() : "";
        return kafkaTemplate.send(payload.originalTopic(), body).thenApply(result -> (Void) null);
    }
}
