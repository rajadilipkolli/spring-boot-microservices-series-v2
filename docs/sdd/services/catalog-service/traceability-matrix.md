# Traceability Matrix: Catalog Service

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:09c218b051daeaf7d7b73d18fe8c888997650c48bc7124ff8a85f2c1184fe5a4 -->

| Requirement | Source Classes / Migrations | Tests |
| :--- | :--- | :--- |
| `CAT-FR-001`–`CAT-FR-005` | `ProductController`, `ProductRepository`, `01`–`05` migrations | `ProductControllerTest`, `ProductServiceTest` |
| `CAT-FR-002` (empty bulk existence check) | `ProductService.productExistsByProductCodes` | `ProductControllerIT.shouldReturnTrueWhenProductCodesParamIsEmpty` |
| `CAT-FR-006` / `CAT-NFR-003` | `InventoryServiceProxy`, `ProductAvailabilityEnricher`, `CircuitBreakerConfig` | `AbstractCircuitBreakerTest`, `CustomResponseStatusExceptionTest` |
| `CAT-FR-007` / `CAT-BR-006` | `ProductMockGeneratorController` | `ProductGeneratorServiceTest` |
| `CAT-BR-001` / `CAT-NFR-002` | `TenantConnectionFactory`, `06`–`08` migrations | `TenantConnectionFactoryTest`, `ProductTenantIT` |
| `CAT-BR-002` / `CAT-NFR-005` | `OutboxService`, `OutboxPublisherService`, `OutboxHousekeepingService`, `09-allow-owner-outbox-rls.sql` | `OutboxPublisherTest`, `OutboxHousekeepingServiceTest`, `OutboxScheduledJobsTest`, `ProductTenantIT` |
| `CAT-BR-005` | `ReactiveRedisConfig`, `ProductCacheGenerationRepository`, `04-product-cache-generation.yaml` | `ProductServiceCachingIntegrationTest`, `ProductCacheFailureTest` |

<!-- /coderabbit-ai-generated:v1 -->
