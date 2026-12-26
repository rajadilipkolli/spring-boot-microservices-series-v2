# Architecture: Catalog Service

- **Entry Point**: `CatalogServiceApplication` (with `CatalogServiceRuntimeHints`).
- **Persistence**: Spring Data R2DBC (`Product`, `ProductRepository`, `OutboxEvent`, `OutboxEventRepositoryImpl`, `ProductCacheGenerationRepository`) with `TenantConnectionFactory` for PostgreSQL RLS and `TsidConfig` for IDs.
- **Caching**: `ReactiveRedisConfig` with cache generation tracking (`ProductCacheGeneration`).
- **Messaging & Outbox**: `CatalogKafkaProducerService`, `OutboxService`, `OutboxPublisherService`, `OutboxHousekeepingService`, `ShedLockConfig`.
- **Downstream Enrichment**: `InventoryServiceProxy` + `ProductAvailabilityEnricher` + `CircuitBreakerConfig`.
- **Controllers**: `ProductController` (`ProductApi`), `ProductMockGeneratorController` (`ProductMockGeneratorApi`), `GlobalExceptionHandler`.

## Outbox & PostgreSQL RLS

- `outbox_events` keeps `ENABLE ROW LEVEL SECURITY` active so the runtime pool (`app_runtime`, `NOSUPERUSER NOBYPASSRLS`) remains strictly tenant-isolated.
- Migration `09-allow-owner-outbox-rls.sql` sets `NO FORCE ROW LEVEL SECURITY` on `outbox_events` so the table owner (`appuser` in CNPG `prod`) can claim and reap cross-tenant rows inside its `SECURITY DEFINER` outbox functions without granting `BYPASSRLS` to any role.
