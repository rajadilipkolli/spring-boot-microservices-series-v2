# API Contracts: Payment Service

- **Base Path**: `/payment-service/api/customers` (`CustomerController`, `CustomerApi`).
- **Operations**:
  - `GET /` (`FindCustomersQuery`), `GET /{id}`, `GET /{id}/orders` (proxies to `order-service` via `OrderProxyService`), `GET /name/{name}`, `GET /by-email` (`email`).
  - `POST /` (create-only: returns `201 Created` or `409 Conflict` on duplicate email, returning `CustomerResponse` including `tenantId`).
  - `PUT /{id}` (updates profile + `amountAvailable`, preserves `amountReserved`), `DELETE /{id}` (soft-delete, `200 OK` with pre-delete `CustomerResponse`).
- **Errors (`GlobalExceptionHandler`, RFC 7807 `ProblemDetail`)**: `CustomerNotFoundException` (`404`), `CustomerExistsException` (`409`), `MethodArgumentNotValidException` (`400`), `ConstraintViolationException` (`400`), `IllegalArgumentException` (`400`), `HttpServerErrorException` (`503`), `CallNotPermittedException` (`503`), `Exception` (`500`).
