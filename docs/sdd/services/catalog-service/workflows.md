# Workflows: Catalog Service

## 1. Product Mutation & Transactional Outbox
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:71e5fa35452149d97c65b025d3f1581777a18c859255b2ae6f45ebba2fadd407 -->

1. Client calls `POST`, `PUT /{id}`, or `DELETE /{id}` on `/catalog-service/api/catalog`.
2. `TenantConnectionFactory` applies tenant context for PostgreSQL RLS.
3. If a `POST` matches an active product by code (ignoring case), the controller returns the existing product with `201 Created`. This branch does not save a product row or create an outbox event.
4. For a product mutation, the product row and `OutboxEvent` row are persisted in the same R2DBC transaction (`OutboxService`).
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:394538b12895367ae258517043c00279ddb42c5df5378ada37fa57ae4c794e59 -->

5. The service guards cache reads while reading (seeding with `Instant.now().toEpochMilli()` via `setIfAbsent` if missing) and atomically incrementing (`INCR`) the Redis generation key (`catalog:product:cache:generation`). Generation or guard failures roll back the mutation; failures deleting old cache keys are logged and tolerated. The guard is removed after transaction completion only when cleanup succeeds and the outcome is not `STATUS_UNKNOWN`; either `STATUS_UNKNOWN` or a Redis cleanup error can leave the guard present (see the orphan recovery note in [operations.md](operations.md)).

<!-- /coderabbit-ai-generated:v1 -->
6. Scheduled `OutboxPublisherService` (under ShedLock) claims cross-tenant rows via `SECURITY DEFINER` outbox functions (`09-allow-owner-outbox-rls.sql`) and publishes to Kafka via `CatalogKafkaProducerService`.
7. `OutboxHousekeepingService` periodically reaps processed outbox rows.

<!-- /coderabbit-ai-generated:v1 -->

## 2. Product Read & Inventory Enrichment
1. Client calls `GET /product-code/{productCode}?fetchInStock=true`.
2. Service reads `catalog:product:cache:generation` (seeding via `setIfAbsent` with `Instant.now().toEpochMilli()` if missing) and bypasses both L1 Caffeine (`hotPageCache`, first-page listing only) and L2 Reactive Redis caches if `catalog:product:cache:generation:pending` is non-empty or Redis generation state is unavailable; falls back to R2DBC on cache miss.
3. `ProductAvailabilityEnricher` calls `InventoryServiceProxy` (guarded by `CircuitBreakerConfig`).
4. Returns enriched product response (or `503` via `CustomResponseStatusException` if the circuit breaker is open).

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:20512252c2c11fc9c6759c3a2a2ab5fc5052606bcf3847b78c23391cb7253e6f -->

## 3. Product Search
1. Client sends `QUERY /catalog-service/api/catalog/search` with optional `term`, `minPrice`, `maxPrice`, `limit`, and `cursor`. Price filtering requires both `minPrice` and `maxPrice`. A lone bound is ignored; the search uses `term` alone if nonempty, or returns the unfiltered product listing.
2. For text-term searches (`term` alone or with price bounds), `ProductRepository` queries use `ORDER BY id + 0 ASC` so PostgreSQL favors the `pg_trgm` GIN indexes (`idx_products_name_trgm`, `idx_products_description_trgm`) over scanning the `id` index.
3. `ProductService` encodes the next opaque cursor from the last row ID and enriches page results via `ProductAvailabilityEnricher`.

<!-- /coderabbit-ai-generated:v1 -->
