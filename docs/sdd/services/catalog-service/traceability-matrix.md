# Traceability Matrix: Catalog Service

| Requirement | Source Classes / Migrations | Tests |
| :--- | :--- | :--- |
| `CAT-FR-001`–`CAT-FR-005` | `ProductController`, `ProductRepository`, `01`–`05` migrations | `ProductControllerTest`, `ProductServiceTest` |
| `CAT-FR-006` / `CAT-NFR-003` | `InventoryServiceProxy`, `ProductAvailabilityEnricher`, `CircuitBreakerConfig` | `AbstractCircuitBreakerTest`, `CustomResponseStatusExceptionTest` |
| `CAT-FR-007` / `CAT-BR-006` | `ProductMockGeneratorController` | `ProductGeneratorServiceTest` |
| `CAT-BR-001` / `CAT-NFR-002` | `TenantConnectionFactory`, `06`–`08` migrations | `TenantConnectionFactoryTest`, `ProductTenantIT` |
| `CAT-BR-002` / `CAT-NFR-005` | `OutboxService`, `OutboxPublisherService`, `OutboxHousekeepingService`, `09-allow-owner-outbox-rls.sql` | `OutboxPublisherTest`, `OutboxHousekeepingServiceTest`, `OutboxScheduledJobsTest`, `ProductTenantIT` |
| `CAT-BR-005` | `ReactiveRedisConfig`, `ProductCacheGenerationRepository`, `04-product-cache-generation.yaml` | `ProductServiceCachingIntegrationTest`, `ProductCacheFailureTest` |
