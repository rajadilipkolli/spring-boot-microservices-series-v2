/*** Licensed under MIT License Copyright (c) 2021-2026 Raja Kolli. ***/
package com.example.paymentservice.common;

import static com.example.paymentservice.utils.AppConstants.PROFILE_TEST;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import com.example.common.dto.OrderDto;
import com.example.paymentservice.PaymentApplication;
import com.example.paymentservice.clients.OrderServiceProxy;
import com.example.paymentservice.jooq.tables.LedgerEntries;
import com.example.paymentservice.jooq.tables.OutboxEvents;
import com.example.paymentservice.jooq.tables.PaymentOperations;
import com.example.paymentservice.repositories.CustomerBalanceRepository;
import com.example.paymentservice.repositories.CustomerDAO;
import com.example.paymentservice.repositories.CustomerRepository;
import com.example.paymentservice.repositories.LedgerRepository;
import com.example.paymentservice.repositories.OutboxEventRepository;
import com.example.paymentservice.repositories.PaymentOperationRepository;
import com.example.paymentservice.services.CustomerService;
import com.example.paymentservice.services.OutboxPublisher;
import com.example.paymentservice.services.PaymentOperationEngine;
import com.example.paymentservice.services.PaymentReconciler;
import com.example.paymentservice.services.listener.KafkaListenerConfig;
import com.example.paymentservice.services.provider.InternalLedgerAdapter;
import io.github.rajadilipkolli.common.test.CommonKafkaContainersConfig;
import io.github.rajadilipkolli.common.test.CommonPostgresqlContainersConfig;
import io.github.rajadilipkolli.common.test.ForegroundSqlTestConfiguration;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

@ActiveProfiles({PROFILE_TEST})
@SpringBootTest(
        webEnvironment = RANDOM_PORT,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"},
        classes = {
            PaymentApplication.class,
            CommonPostgresqlContainersConfig.class,
            CommonKafkaContainersConfig.class,
            ForegroundSqlTestConfiguration.class
        })
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {

    @Autowired protected MockMvc mockMvc;

    @Autowired protected MockMvcTester mockMvcTester;

    @Autowired protected JsonMapper jsonMapper;

    @Autowired protected KafkaTemplate<String, OrderDto> kafkaTemplate;

    @MockitoSpyBean protected CustomerRepository customerRepository;

    @MockitoSpyBean protected CustomerBalanceRepository customerBalanceRepository;

    @Autowired protected CustomerDAO customerDAO;

    @Autowired protected KafkaListenerConfig kafkaListenerConfig;

    @Autowired protected CustomerService customerService;

    @MockitoBean protected OrderServiceProxy orderServiceProxy;

    @Autowired protected PaymentOperationRepository paymentOperationRepository;

    @Autowired protected LedgerRepository ledgerRepository;

    @Autowired protected OutboxEventRepository outboxEventRepository;

    @Autowired protected PaymentOperationEngine paymentOperationEngine;

    @Autowired protected DSLContext dslContext;

    @BeforeEach
    void clearPaymentState() {
        dslContext.deleteFrom(LedgerEntries.LEDGER_ENTRIES).execute();
        dslContext.deleteFrom(PaymentOperations.PAYMENT_OPERATIONS).execute();
        dslContext.deleteFrom(OutboxEvents.OUTBOX_EVENTS).execute();
    }

    @Autowired protected OutboxPublisher outboxPublisher;

    @Autowired protected PaymentReconciler paymentReconciler;

    @Autowired protected PlatformTransactionManager transactionManager;

    @Autowired protected InternalLedgerAdapter ledgerAdapter;

    @Autowired protected KafkaConnectionDetails kafkaConnectionDetails;

    @MockitoSpyBean protected OutboxEventRepository outboxRepositorySpy;
}
