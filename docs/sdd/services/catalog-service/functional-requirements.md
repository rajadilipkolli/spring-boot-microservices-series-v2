# Functional Requirements: Catalog Service

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:706c2ba9607958f729d538ea465cd7ca3b288c6dd51aae40cfcee08b61530ca2 -->

- **CAT-FR-001 (Cursor Listing & Lookup)**: Support cursor-paginated listing (`GET /catalog-service/api/catalog?limit=&cursor=`, `limit` 1..100, default 10), lookup by ID (`GET /id/{id}`), and lookup by product code (`GET /product-code/{productCode}` with optional `fetchInStock`, `delay`). Offset pagination, `COUNT(*)`, and `OFFSET` queries are permanently removed.
- **CAT-FR-002 (Existence Check)**: Support bulk existence checks (`GET /exists?productCodes=...`) and a single literal code (`GET /exists?productCode=...`).
- **CAT-FR-003 (Search)**: Support filtered cursor-paginated search (`QUERY /search` with `term`, `minPrice`, `maxPrice`, `limit`, `cursor`).
- **CAT-FR-004 (Create & Restore)**: Support `POST` (`201 Created`, idempotent by default, restores soft-deleted products); support `failIfExists=true` for `409 Conflict` on an active code.
- **CAT-FR-005 (Update & Soft-Delete)**: Support `PUT /{id}` and `DELETE /{id}` (soft-delete returning `200` with pre-delete payload or empty `404`).
- **CAT-FR-006 (Inventory Enrichment)**: Enrich listing and search results, and optionally enrich single product reads, with stock availability via `ProductAvailabilityEnricher`. Availability is updated asynchronously from the `inventory-availability` Kafka topic (`InventoryAvailabilityConsumer`, consumer group `catalog-service-availability`, DLQ `inventory-availability-dlt-catalog`) into the tenant-scoped Redis hash `catalog:availability:v2:{tenantId}` using an atomic revision compare-and-set Lua script; the bounded Redis write completes on the Kafka listener thread before acknowledgement, and transient Redis failures propagate to binder retries/DLQ. With `application.availability.projection-only=false` (default canary), missing codes fall back to `inventory-service` HTTP and an open batch breaker degrades missing codes to `inStock=false`; with `projection-only=true`, listing and search reads make zero inventory HTTP calls and treat unknown codes or unavailable Redis as `inStock=false`. An open single product breaker continues to return HTTP `503` for a lookup that calls inventory.
- **CAT-FR-007 (Mock Generation)**: Support `POST /catalog-service/api/catalog/generate` requiring `Idempotency-Key` and optional `batchSize` (`1..10000`).

<!-- /coderabbit-ai-generated:v1 -->
