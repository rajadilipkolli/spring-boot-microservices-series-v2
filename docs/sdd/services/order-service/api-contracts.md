# API Contracts: Order Service

- **Base Path**: `/order-service/api/orders` (`OrderController`, `OrderApi`).
- **Operations**:
  - `GET /` (`OrderPaginationRequest`), `GET /{id}` (optional `delay`; Resilience4j fallback returns `503`), `GET /customer/{id}`, `GET /search` (`term`, `mode=keyword|similarity`, `customerId`, `status`, `threshold`).
  - `POST /` (optional `Idempotency-Key`; returns `201 Created`), `PUT /{id}` (`200 OK`), `DELETE /{id}` (soft-delete, `202 Accepted`).
  - `POST /generate` (requires `Idempotency-Key`, optional `batchSize` `1..10000`).
- **Errors (`GlobalExceptionHandler`, RFC 9457 `ProblemDetail`)**: `OrderNotFoundException` (`404`), `ProductNotFoundException` (`404`), `EntityNotFoundException` (`404`), `MethodArgumentNotValidException` (`400`), `ConstraintViolationException` (`400`), `IllegalArgumentException` (`400`), `Exception` (`500`).
