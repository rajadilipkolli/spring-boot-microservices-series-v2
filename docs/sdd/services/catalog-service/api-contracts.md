# API Contracts: Catalog Service

- **Base Path**: `/catalog-service/api/catalog` (`ProductController`, `ProductApi`).
- **Operations**:
  - `GET` on the base path (`limit` 1..100, default 10; optional opaque `cursor`; returns `ProductCursorResponse {data, hasNext, nextCursor}`), `GET /id/{id}`, `GET /product-code/{productCode}` (optional `fetchInStock`, `delay`), `GET /exists` (bulk `productCodes` or one literal `productCode`), `QUERY /search` (`term`, `minPrice`, `maxPrice`, `limit`, `cursor`).
  - `POST` on the base path (`201 Created`, idempotent by default / restores soft-deleted; `failIfExists=true` returns `409` for an active code), `PUT /{id}`, `DELETE /{id}` (soft-delete, `200` with pre-delete response or empty `404`).
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b2947585782e840c23437f5cb8c820226ca20b74b077f3a90b0f5641288d528d -->

- **Empty bulk existence check**: `GET /exists?productCodes=` returns `200 OK` with `{"exists": true}`.
- **Mock Generator**: `POST /catalog-service/api/catalog/generate` (requires `Idempotency-Key`, optional `batchSize` `1..10000`).

<!-- /coderabbit-ai-generated:v1 -->
- **Errors**:
  - `ErrorResponseException` subclasses: `ProductNotFoundException` (`404`), `ProductAlreadyExistsException` (`409`), `CustomResponseStatusException` (`503` on open inventory circuit breaker).
  - `GlobalExceptionHandler`: `WebExchangeBindException` (`400`), `ConstraintViolationException` (`400`), `DataBufferLimitException` (`413`), `DataIntegrityViolationException` (`409`), `OptimisticLockingFailureException` (`409`).
