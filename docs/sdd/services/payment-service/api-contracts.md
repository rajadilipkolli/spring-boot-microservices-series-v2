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
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5ccd0d456206429caa33fdef409bffcd388c45b7128761082722408208a6485e -->

- **Errors (`GlobalExceptionHandler`, RFC 7807 `ProblemDetail`)**: `CustomerNotFoundException` (`404`), `CustomerExistsException` (`409`), `MethodArgumentNotValidException` (`400`), `ConstraintViolationException` (`400`), `IllegalArgumentException` (`400`), `HttpServerErrorException` (`503`), `CallNotPermittedException` (`503`), `Exception` (`500`).

## Dead-letter administration

Base path: `/api/admin/dlt/records` (gateway prefix: `/payment-service`). Requires a valid bearer token with the Keycloak `retailstore-webapp` client role `ADMIN`. Access is denied without JWT configuration.

| Method and relative path | Success (200) |
| --- | --- |
| GET (base path) | Records, newest first. Optional `status`: `PENDING`, `REPLAYED`, or `QUARANTINED`. |
| GET `/{id}` | Stored record including payload and tenant ID. |
| POST `/{id}/replay` | Republish to the original topic with the stored tenant, then return the updated record. |
| POST `/{id}/quarantine` | Mark the record `QUARANTINED` and return it. |

Unknown IDs return 404. Replay increments the retry count and marks the record `REPLAYED` only after Kafka acknowledges publication. Failure or timeout returns an error and leaves the record retryable. A timeout can mean delivery is uncertain. Records without a stored tenant follow the consumer’s missing-tenant policy.


<!-- /coderabbit-ai-generated:v1 -->
