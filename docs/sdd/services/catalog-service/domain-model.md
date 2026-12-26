# Domain Model: Catalog Service

| Type | Responsibility |
| :--- | :--- |
| `Product` | Core product catalog aggregate persisted via R2DBC (`ProductRepository`) with TSID IDs (`TsidConfig`), `tenant_id`, and soft-delete flag. |
| `OutboxEvent` | Transactional outbox record persisted via `OutboxEventRepositoryImpl` for reliable Kafka publishing. |
| `ProductCacheGeneration` | Cache generation counter entity (`ProductCacheGenerationRepository`) coordinating Redis cache invalidation. |
| `ProductController` / `ProductApi` | REST controller and OpenAPI interface for catalog CRUD, lookup, exists, and search. |
| `ProductMockGeneratorController` / `ProductMockGeneratorApi` | REST controller and OpenAPI interface for mock product generation. |
| `ProductAvailabilityEnricher` | Enriches product responses with live stock status from `inventory-service` via `InventoryServiceProxy`. |
