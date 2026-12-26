# Testing: Catalog Service

## Test Inventory
- **Architecture Tests**:
  - `CatalogServiceArchitectureTest`
- **Unit Tests**:
  - `CustomResponseStatusExceptionTest`
  - `OutboxHousekeepingServiceTest`
  - `OutboxPublisherTest`
  - `OutboxScheduledJobsTest`
  - `ProductCacheFailureTest`
  - `ProductGeneratorServiceTest`
  - `ProductServiceTest`
  - `TenantConnectionFactoryTest`
- **Integration Tests**:
  - `OutboxEventRepositoryIT`
  - `ProductControllerIT`
  - `ProductControllerTest`
  - `ProductServiceCachingIntegrationTest`
  - `ProductServiceConcurrencyIT`
  - `ProductTenantIT`
  - `SwaggerConfigIntegrationTest`
  - Support classes: `AbstractCircuitBreakerTest`, `AbstractIntegrationTest`, `TestCatalogServiceApplication`, `TestKafkaListenerConfig`, `TestWebClientConfig`
- **Contract Tests**:
  - `BaseContractTest`
