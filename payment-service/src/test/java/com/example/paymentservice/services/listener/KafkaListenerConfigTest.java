/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.services.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.common.dto.OrderDto;
import com.example.common.multitenancy.TenantProperties;
import com.example.paymentservice.services.DltRecordService;
import com.example.paymentservice.services.PaymentOrderManageService;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.nio.charset.StandardCharsets;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class KafkaListenerConfigTest {

    private PaymentOrderManageService paymentOrderManageService;
    private KafkaListenerConfig kafkaListenerConfig;
    private DltRecordService dltRecordService;
    private ValidatorFactory validatorFactory;

    @BeforeEach
    void setUp() {
        paymentOrderManageService = mock(PaymentOrderManageService.class);
        TenantProperties tenantProperties = new TenantProperties();
        dltRecordService = mock(DltRecordService.class);
        JsonMapper jsonMapper = JsonMapper.builder().build();
        validatorFactory = Validation.buildDefaultValidatorFactory();
        kafkaListenerConfig =
                new KafkaListenerConfig(
                        paymentOrderManageService,
                        jsonMapper,
                        validatorFactory.getValidator(),
                        tenantProperties,
                        dltRecordService);
    }

    @Test
    void failedCapturePropagatesAndReleasesLatch() {
        ConsumerRecord<String, String> record =
                new ConsumerRecord<>("orders.dlt", 0, 1L, null, "malformed");
        record.headers().add("X-Tenant-Id", "shop-a".getBytes(StandardCharsets.UTF_8));
        when(dltRecordService.saveDltRecord(
                        "orders", "orders.dlt", -1, -1L, null, "malformed", null, null, "shop-a"))
                .thenThrow(new IllegalStateException("database unavailable"));
        assertThatThrownBy(() -> kafkaListenerConfig.dlt(record))
                .hasMessage("database unavailable");
        assertThat(kafkaListenerConfig.getDeadLetterLatch().getCount()).isZero();
    }

    @AfterEach
    void tearDown() {
        validatorFactory.close();
    }

    /**
     * Verifies that a NEW order containing a null item throws IllegalArgumentException and never
     * invokes reserve.
     */
    @Test
    void onEventWhenOrderContainsNullItemThrowsIllegalArgumentException() {
        String payload =
                """
                {"orderId":1,"customerId":1,"status":"NEW","source":"WEB","items":[null],"attemptId":"att-1"}
                """;

        assertThatThrownBy(() -> kafkaListenerConfig.onEvent(payload))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Payload validation failed");

        verify(paymentOrderManageService, never()).reserve(any());
    }

    /** Verifies that a valid NEW order is passed to the payment reservation service. */
    @Test
    void onEventWhenOrderIsValidInvokesReserve() {
        String payload =
                """
                {"orderId":1,"customerId":1,"status":"NEW","source":"WEB","items":[{"itemId":1,"productId":"P1","quantity":1,"productPrice":10.0}],"attemptId":"att-1"}
                """;

        kafkaListenerConfig.onEvent(payload);

        verify(paymentOrderManageService).reserve(any(OrderDto.class));
    }
}
