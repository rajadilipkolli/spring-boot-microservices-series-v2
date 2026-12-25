# Architecture: Catalog Service

- **Entry Point**: `CatalogServiceApplication` (with `CatalogServiceRuntimeHints`).
- **Persistence**: Spring Data R2DBC (`Product`, `ProductRepository`, `OutboxEvent`, `OutboxEventRepositoryImpl`, `ProductCacheGenerationRepository`) with `TenantConnectionFactory` for PostgreSQL RLS and `TsidConfig` for IDs.
- **Caching**: `ReactiveRedisConfig` with cache generation tracking (`ProductCacheGeneration`).
- **Messaging & Outbox**: `CatalogKafkaProducerService`, `OutboxService`, `OutboxPublisherService`, `OutboxHousekeepingService`, `ShedLockConfig`.
- **Downstream Enrichment**: `InventoryServiceProxy` + `ProductAvailabilityEnricher` + `CircuitBreakerConfig`.
- **Controllers**: `ProductController` (`ProductApi`), `ProductMockGeneratorController` (`ProductMockGeneratorApi`), `GlobalExceptionHandler`.
