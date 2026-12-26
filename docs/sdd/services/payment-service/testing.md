# Testing: Payment Service

## Test Inventory
- **Architecture Tests**:
  - `PaymentServiceArchitectureTest`
- **Unit Tests**:
  - `CustomerServiceTest`
  - `DltRecordServiceTest`
  - `InitializerTest`
  - `KafkaListenerConfigTest`
  - `OrderProxyServiceTest`
  - `OutboxPublisherTest`
  - `PaymentOrderManageServiceTest`
  - `TsidRecordListenerTest`
- **Integration Tests**:
  - `ConsumerProtocolIntegrationTest`
  - `CustomerControllerTest`
  - `CustomerRepositoryIntegrationTest`
  - `CustomerServiceIntegrationTest`
  - `DltAdminControllerTest`
  - `DurablePaymentOperationsIntegrationTest`
  - `KafkaListenerConfigIntegrationTest`
  - `SwaggerConfigIntegrationTest`
  - Support classes: `AbstractIntegrationTest`, `TestPaymentApplication`, `TestData`
- **Contract Tests**:
  - `BaseContractTest`
