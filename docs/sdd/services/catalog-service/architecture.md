# Architecture: Catalog Service

- **Entry Point**: `CatalogServiceApplication` (with `CatalogServiceRuntimeHints`).
- **Persistence**: Spring Data R2DBC (`Product`, `ProductRepository`, `OutboxEvent`, `OutboxEventRepositoryImpl`) with `TenantConnectionFactory` for PostgreSQL RLS and `TsidConfig` for IDs. Text-search cursor queries in `ProductRepository` use `ORDER BY id + 0 ASC` so PostgreSQL's planner favors the `pg_trgm` GIN indexes (`idx_products_name_trgm`, `idx_products_description_trgm`) over an ascending `id` B-tree scan.
- **Caching**: Two-level caching in `ProductService` — L1 in-process Caffeine (`hotPageCache`, 20s TTL, max 200 entries for first-page cursor reads) and L2 Reactive Redis (`ReactiveRedisConfig`, 5m TTL) — with Redis-backed cache generation tracking (`catalog:product:cache:generation` atomic `INCR`, seeded via `setIfAbsent` with `Instant.now().toEpochMilli()` when missing so a Redis flush cannot reuse low generations still live in `hotPageCache`, and pending mutation guard `catalog:product:cache:generation:pending`).
- **Messaging & Outbox**: `CatalogKafkaProducerService`, `OutboxService`, `OutboxPublisherService`, `OutboxHousekeepingService`, `ShedLockConfig`.
- **Downstream Enrichment**: `InventoryServiceProxy` + `ProductAvailabilityEnricher` + `CircuitBreakerConfig`.
- **Controllers**: `ProductController` (`ProductApi`), `ProductMockGeneratorController` (`ProductMockGeneratorApi`), `GlobalExceptionHandler`.

## Outbox & PostgreSQL RLS

- `outbox_events` keeps `ENABLE ROW LEVEL SECURITY` active so the runtime pool (`app_runtime`, `NOSUPERUSER NOBYPASSRLS`) remains strictly tenant-isolated.
- Migration `09-allow-owner-outbox-rls.sql` sets `NO FORCE ROW LEVEL SECURITY` on `outbox_events` so the table owner (`appuser` in CNPG `prod`) can claim and reap cross-tenant rows inside its `SECURITY DEFINER` outbox functions without granting `BYPASSRLS` to any role.
