# API Contracts: Order Service

- **Base Path**: `/order-service/api/orders` (`OrderController`, `OrderApi`).
- **Operations**:
  - `GET /` (`OrderPaginationRequest`, `Sort`) -> `PagedResult<OrderResponse>` (`200 OK`).
  - `GET /{id}` (optional `delay` seconds; Resilience4j `@CircuitBreaker`, `@RateLimiter`, `@Bulkhead` fallback returns `503 Service Unavailable` with `OrderResponse.emptyResponse(id)`).
  - `GET /customer/{id}` (`Pageable`) -> `PagedResult<OrderResponse>` (`200 OK`).
  - `GET /search` (`term`, `mode=keyword|similarity`, optional `customerId`, `status`, `threshold` `0.0..1.0` default `0.3`, `Pageable`) -> `PagedResult<OrderResponse>` (`200 OK`).
  - `POST /` (optional `Idempotency-Key` header, `OrderRequest`) -> `201 Created` with `Location: /api/orders/{id}` and `OrderResponse`.
  - `PUT /{id}` (`OrderRequest`) -> `200 OK` with `OrderResponse`.
  - `DELETE /{id}` (soft-delete active order) -> `202 Accepted` (empty body).
  - `POST /generate` (required `Idempotency-Key` header, optional `batchSize` `1..10000`) -> `200 OK` with `GenericResponse(true)`.
- **Errors (`GlobalExceptionHandler`, RFC 9457 `ProblemDetail`)**: `OrderNotFoundException` (`404`), `ProductNotFoundException` (`404`), `EntityNotFoundException` (`404`), `MethodArgumentNotValidException` (`400`), `ConstraintViolationException` (`400`), `IllegalArgumentException` (`400`), `Exception` (`500`).
- **Spring Cloud Contracts**: Located under `order-service/src/test/resources/contracts/api-gateway/` (see [Testing](testing.md)).
