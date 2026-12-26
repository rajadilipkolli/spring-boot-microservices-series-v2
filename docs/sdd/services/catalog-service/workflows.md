# Workflows: Catalog Service

## 1. Product Mutation & Transactional Outbox
1. Client calls `POST`, `PUT /{id}`, or `DELETE /{id}` on `/catalog-service/api/catalog`.
2. `TenantConnectionFactory` applies tenant context for PostgreSQL RLS.
3. Product row and `OutboxEvent` row are persisted in the same R2DBC transaction (`OutboxService`).
4. `ProductCacheGeneration` is bumped to invalidate stale Redis cache entries.
5. Scheduled `OutboxPublisherService` (under ShedLock) claims cross-tenant rows via `SECURITY DEFINER` outbox functions (`09-allow-owner-outbox-rls.sql`) and publishes to Kafka via `CatalogKafkaProducerService`.
6. `OutboxHousekeepingService` periodically reaps processed outbox rows.

## 2. Product Read & Inventory Enrichment
1. Client calls `GET /product-code/{productCode}?fetchInStock=true`.
2. Service checks Reactive Redis cache keyed by `ProductCacheGeneration`; falls back to R2DBC on miss.
3. `ProductAvailabilityEnricher` calls `InventoryServiceProxy` (guarded by `CircuitBreakerConfig`).
4. Returns enriched product response (or `503` via `CustomResponseStatusException` if the circuit breaker is open).
