# API Contracts: Catalog Service

- **Base Path**: `/catalog-service/api/catalog` (`ProductController`, `ProductApi`).
- **Operations**:
  - `GET` on the base path (`limit` 1..100, default 10; optional opaque `cursor`; returns `ProductCursorResponse {data, hasNext, nextCursor}`), `GET /id/{id}`, `GET /product-code/{productCode}` (optional `fetchInStock`, `delay`), `GET /exists` (bulk `productCodes` or one literal `productCode`), `GET /search` (`term`, `minPrice`, `maxPrice`, `limit`, `cursor`).
  - `POST` on the base path (`201 Created`, idempotent by default / restores soft-deleted; `failIfExists=true` returns `409` for an active code), `PUT /{id}`, `DELETE /{id}` (soft-delete, `200` with pre-delete response or empty `404`).
- **Mock Generator**: `POST /catalog-service/api/catalog/generate` (requires `Idempotency-Key`, optional `batchSize` `1..10000`).
- **Errors**:
  - `ErrorResponseException` subclasses: `ProductNotFoundException` (`404`), `ProductAlreadyExistsException` (`409`), `CustomResponseStatusException` (`503` on open inventory circuit breaker).
  - `GlobalExceptionHandler`: `WebExchangeBindException` (`400`), `ConstraintViolationException` (`400`), `DataBufferLimitException` (`413`), `DataIntegrityViolationException` (`409`), `OptimisticLockingFailureException` (`409`).
