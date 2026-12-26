# Functional Requirements: Catalog Service

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:706c2ba9607958f729d538ea465cd7ca3b288c6dd51aae40cfcee08b61530ca2 -->

- **CAT-FR-001 (Paginated Listing & Lookup)**: Support paginated listing (`GET`), lookup by ID (`GET /id/{id}`), and lookup by product code (`GET /product-code/{productCode}` with optional `fetchInStock`, `delay`).
- **CAT-FR-002 (Existence Check)**: Support bulk existence check (`GET /exists?productCodes=...`).
- **CAT-FR-003 (Search)**: Support filtered search (`GET /search` with `term`, `minPrice`, `maxPrice`, paging).
- **CAT-FR-004 (Create & Restore)**: Support `POST` (`201 Created`, idempotent and restores soft-deleted products).
- **CAT-FR-005 (Update & Soft-Delete)**: Support `PUT /{id}` and `DELETE /{id}` (soft-delete returning `200` with pre-delete payload or empty `404`).
- **CAT-FR-006 (Inventory Enrichment)**: Enrich listing and search results, and optionally enrich single product reads, with stock availability via `ProductAvailabilityEnricher`. When a request reaches inventory enrichment while the batch breaker is open, the inventory stream is empty and listing and search return products with `inStock=false`; a cache hit may still return a previously cached listing with `inStock=true` without calling inventory (`ProductService`). An open single product breaker returns HTTP `503` for a lookup that calls inventory.
- **CAT-FR-007 (Mock Generation)**: Support `POST /catalog-service/api/catalog/generate` requiring `Idempotency-Key` and optional `batchSize` (`1..10000`).

<!-- /coderabbit-ai-generated:v1 -->
