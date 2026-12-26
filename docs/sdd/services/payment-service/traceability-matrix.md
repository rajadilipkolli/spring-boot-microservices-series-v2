# Traceability Matrix: Payment Service

| Requirement | Source Classes / Migrations | Tests |
| :--- | :--- | :--- |
| `PAY-FR-001` / `PAY-BR-005` | `CustomerController`, `CustomerService`, `CustomerRepositoryImpl` | `CustomerControllerTest`, `CustomerServiceTest`, `CustomerServiceIntegrationTest`, `CustomerRepositoryIntegrationTest` |
| `PAY-FR-002` | `OrderProxyService`, `OrderServiceProxy` | `OrderProxyServiceTest` |
| `PAY-FR-003` / `PAY-NFR-003` | `PaymentOperationEngine`, `Reserve/Capture/ReleaseLedgerOperationStrategy`, `TimeoutGuardedPaymentProvider` | `DurablePaymentOperationsIntegrationTest` |
| `PAY-FR-004` | `KafkaListenerConfig`, `PaymentOrderManageService`, `PaymentOperationEngine`, `InternalLedgerAdapter` | `KafkaListenerConfigTest`, `KafkaListenerConfigIntegrationTest`, `ConsumerProtocolIntegrationTest`, `PaymentOrderManageServiceTest` |
| `PAY-FR-005` / `PAY-BR-003` | `OutboxPublisher`, `OutboxEventRepositoryImpl`, `13-allow-owner-outbox-rls.sql` | `OutboxPublisherTest` |
| `PAY-FR-007` / `PAY-BR-006` | `DltAdminController`, `DltRecordService`, `12-create_dlt_records_table.sql` | `DltAdminControllerTest`, `DltRecordServiceTest` |
| `PAY-BR-001` | jOOQ-only (`JooqConfig`) | `PaymentServiceArchitectureTest` |
