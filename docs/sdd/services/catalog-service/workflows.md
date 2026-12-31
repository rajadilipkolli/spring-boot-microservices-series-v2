# Workflows: Catalog Service

## 1. Product Mutation & Transactional Outbox
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:71e5fa35452149d97c65b025d3f1581777a18c859255b2ae6f45ebba2fadd407 -->

1. Client calls `POST`, `PUT /{id}`, or `DELETE /{id}` on `/catalog-service/api/catalog`.
2. `TenantConnectionFactory` applies tenant context for PostgreSQL RLS.
3. If a `POST` matches an active product by code (ignoring case), the controller returns the existing product with `201 Created`. This branch does not save a product row or create an outbox event.
4. For a product mutation, the product row and `OutboxEvent` row are persisted in the same R2DBC transaction (`OutboxService`).
5. Redis cache generation key (`catalog:product:cache:generation`) is atomically incremented to invalidate stale Redis cache entries.
6. Scheduled `OutboxPublisherService` (under ShedLock) claims cross-tenant rows via `SECURITY DEFINER` outbox functions (`09-allow-owner-outbox-rls.sql`) and publishes to Kafka via `CatalogKafkaProducerService`.
7. `OutboxHousekeepingService` periodically reaps processed outbox rows.

<!-- /coderabbit-ai-generated:v1 -->

## 2. Product Read & Inventory Enrichment
1. Client calls `GET /product-code/{productCode}?fetchInStock=true`.
2. Service checks Reactive Redis cache keyed by `catalog:product:cache:generation`; falls back to R2DBC on miss.
3. `ProductAvailabilityEnricher` calls `InventoryServiceProxy` (guarded by `CircuitBreakerConfig`).
4. Returns enriched product response (or `503` via `CustomResponseStatusException` if the circuit breaker is open).
