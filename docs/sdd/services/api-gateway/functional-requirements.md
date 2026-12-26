# Functional Requirements: API Gateway

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:aef6a5bdb03eb8885c69d3afdab0ea0d197fe890a143fd183e97e10a271a98e5 -->

- **GW-FR-001 (Downstream Routing)**: Route `/catalog-service/**`, `/inventory-service/**`, `/order-service/**`, and `/payment-service/**` with `TokenRelay=`.
- **GW-FR-002 (Authentication & Tenant Propagation)**: Enforce JWT authentication on non-public paths and, when `app.multitenancy.enabled=true` (the default), validate `tenant_id` and forward it as `X-Tenant-Id`.
- **GW-FR-003 (Rate Limiting)**: Apply Redis-backed `RequestRateLimiter` on `/order-service/**`.
- **GW-FR-004 (Circuit Breaker & Fallback)**: Wrap `/inventory-service/**` with a circuit breaker forwarding to `/fallback/api/inventory` returning `503 ProblemDetail`.
- **GW-FR-005 (Retry on Catalog Reads)**: Apply `GET` retry policy on `/catalog-service/**`.
- **GW-FR-006 (Mock Data Generation)**: Expose `POST /api/v1/generate?batchSize=1..10000` (`GenerateController` / `GenerateAPI`) orchestrating `catalog-service`, `inventory-service`, and `order-service`.

<!-- /coderabbit-ai-generated:v1 -->
