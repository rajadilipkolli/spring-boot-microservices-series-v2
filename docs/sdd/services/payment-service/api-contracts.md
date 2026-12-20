# API Contracts: Payment Service

- **Base Path**: `/payment-service/api/customers` (`CustomerController`, `CustomerApi`).
- **Operations**:
  - `GET` on the base path with no trailing slash (`FindCustomersQuery`), `GET /{id}`, `GET /{id}/orders` (proxies to `order-service` via `OrderProxyService`), `GET /name/{name}`, `GET /by-email` (`email`).
  - `POST` on the base path with no trailing slash (create-only: returns `201 Created` or `409 Conflict` on duplicate email, returning `CustomerResponse` including `tenantId`).
  - `PUT /{id}` (updates profile + `amountAvailable`, preserves `amountReserved`), `DELETE /{id}` (soft-delete, `200 OK` with pre-delete `CustomerResponse`).
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9a651c6dc5ec4f3160e3fdf5e2a98d00849e6003ff9a0fda5270e1822249c168 -->

- **Tenant selection for customer creation**: With JWT authentication disabled, `X-Tenant-Id` selects the tenant. An authenticated JWT’s `tenant_id` claim selects the tenant instead of the header; a missing or blank claim returns `400`. When JWT authentication is enabled, the header is ignored. If no tenant is resolved and strict mode is disabled, `app.multitenancy.default-tenant` is used (`default` in payment-service); strict mode rejects a missing tenant.

<!-- /coderabbit-ai-generated:v1 -->
- **Errors (`GlobalExceptionHandler`, RFC 7807 `ProblemDetail`)**: `CustomerNotFoundException` (`404`), `CustomerExistsException` (`409`), `MethodArgumentNotValidException` (`400`), `ConstraintViolationException` (`400`), `IllegalArgumentException` (`400`), `HttpServerErrorException` (`503`), `CallNotPermittedException` (`503`), `Exception` (`500`).
