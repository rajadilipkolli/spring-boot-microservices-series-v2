/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.common.kafka.dlt.DltRecordPayload;
import com.example.common.multitenancy.TenantProperties;
import com.example.paymentservice.config.ApplicationProperties;
import com.example.paymentservice.entities.DltRecord;
import com.example.paymentservice.entities.DltRecordStatus;
import com.example.paymentservice.repositories.DltRecordRepository;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;

class DltRecordServiceTest {

    private DltRecordRepository dltRecordRepository;
    private KafkaTemplate<String, String> kafkaTemplate;
    private DltRecordService dltRecordService;

    @BeforeEach
    void setUp() {
        dltRecordRepository = mock(DltRecordRepository.class);
        kafkaTemplate = mock(KafkaTemplate.class);
        dltRecordService =
                new DltRecordService(
                        dltRecordRepository,
                        kafkaTemplate,
                        new TenantProperties(),
                        new ApplicationProperties());
    }

    @Test
    void replayPublishesToOriginalTopicAndMarksReplayed() {
        DltRecord record = new DltRecord();
        record.setTenantId("shop-a");
        record.setOriginalTopic("orders");
        record.setDltTopic("orders.dlt");
        record.setMessageKey("order-1");
        record.setPayload("{\"orderId\":1}");
        record.setStatus(DltRecordStatus.PENDING);
        record.setRetryCount(0);

        when(dltRecordRepository.findById(1L)).thenReturn(Optional.of(record));
        when(dltRecordRepository.save(any(DltRecord.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        Optional<DltRecord> result = dltRecordService.replay(1L);

        assertThat(result).isPresent();
        assertThat(result.get().getStatus()).isEqualTo(DltRecordStatus.REPLAYED);
        assertThat(result.get().getRetryCount()).isEqualTo(1);
        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.captor();
        verify(kafkaTemplate).send(sent.capture());
        assertThat(sent.getValue().topic()).isEqualTo("orders");
        assertThat(sent.getValue().key()).isEqualTo("order-1");
        assertThat(sent.getValue().value()).isEqualTo("{\"orderId\":1}");
        assertThat(sent.getValue().headers().lastHeader("X-Tenant-Id").value())
                .isEqualTo("shop-a".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void failedSendLeavesLegacyRecordRetryableWithoutOperatorTenant() {
        DltRecord record = new DltRecord();
        record.setOriginalTopic("orders");
        when(dltRecordRepository.findById(1L)).thenReturn(Optional.of(record));
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(
                        CompletableFuture.failedFuture(
                                new IllegalArgumentException("send failed")));

        assertThatThrownBy(() -> dltRecordService.replay(1L)).hasRootCauseMessage("send failed");
        assertThat(record.getStatus()).isEqualTo(DltRecordStatus.PENDING);
        assertThat(record.getRetryCount()).isZero();
        verify(dltRecordRepository, never()).save(any());
        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.captor();
        verify(kafkaTemplate).send(sent.capture());
        assertThat(sent.getValue().headers().lastHeader("X-Tenant-Id").value()).isNull();
    }

    @Test
    void quarantineMarksRecordQuarantined() {
        DltRecord record = new DltRecord();
        record.setTenantId("shop-a");
        record.setOriginalTopic("orders");
        record.setDltTopic("orders.dlt");
        record.setStatus(DltRecordStatus.PENDING);

        when(dltRecordRepository.findById(2L)).thenReturn(Optional.of(record));
        when(dltRecordRepository.save(any(DltRecord.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Optional<DltRecord> result = dltRecordService.quarantine(2L);

        assertThat(result).isPresent();
        assertThat(result.get().getStatus()).isEqualTo(DltRecordStatus.QUARANTINED);
    }

    @Test
    void reprocessFailsWhenOriginalTopicIsBlank() {
        DltRecordPayload payload =
                DltRecordPayload.builder().originalTopic(" ").payload("{}").build();

        CompletableFuture<Void> future = dltRecordService.reprocess(payload);

        assertThatThrownBy(future::join).hasCauseInstanceOf(IllegalArgumentException.class);
    }
}
