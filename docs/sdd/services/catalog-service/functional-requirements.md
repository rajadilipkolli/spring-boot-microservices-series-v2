# Functional Requirements: Catalog Service

- **CAT-FR-001 (Paginated Listing & Lookup)**: Support paginated listing (`GET`), lookup by ID (`GET /id/{id}`), and lookup by product code (`GET /product-code/{productCode}` with optional `fetchInStock`, `delay`).
- **CAT-FR-002 (Existence Check)**: Support bulk existence check (`GET /exists?productCodes=...`).
- **CAT-FR-003 (Search)**: Support filtered search (`GET /search` with `term`, `minPrice`, `maxPrice`, paging).
- **CAT-FR-004 (Create & Restore)**: Support `POST` (`201 Created`, idempotent and restores soft-deleted products).
- **CAT-FR-005 (Update & Soft-Delete)**: Support `PUT /{id}` and `DELETE /{id}` (soft-delete returning `200` with pre-delete payload or empty `404`).
- **CAT-FR-006 (Inventory Enrichment)**: Optionally enrich product reads with stock availability from `inventory-service` via `ProductAvailabilityEnricher` and circuit breaker (`503` on open breaker).
- **CAT-FR-007 (Mock Generation)**: Support `POST /catalog-service/api/catalog/generate` requiring `Idempotency-Key` and optional `batchSize` (`1..10000`).
