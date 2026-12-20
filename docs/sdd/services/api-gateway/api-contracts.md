# API Contracts: API Gateway

- **Downstream Routes**: `/catalog-service/**`, `/inventory-service/**`, `/order-service/**`, `/payment-service/**` (all apply `TokenRelay=`; `order-service` adds Redis `RequestRateLimiter`, `inventory-service` adds `CircuitBreaker` forwarding to `/fallback/api/inventory`, `catalog-service` adds `GET` `Retry`). `TenantWebFilter` (`microservices-common`) enforces the JWT `tenant_id` claim (`400` if missing on authenticated JWTs) and replaces `X-Tenant-Id`. `ObservabilityWebFilter` propagates `X-Trace-Id`.
- **Fallback**: `/fallback/api/inventory` (`""`, `"/"`, `"/{id}"`) returns RFC `ProblemDetail` (`503`, `title: "Inventory Service Unavailable"`, `type: urn:problem-type:inventory-service-unavailable`).
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:014091377dcc83eb0161ae741466bc15c4f7249c8e74820f3c8d3b67bf18c6b3 -->

- **Generation**: For `POST /api/v1/generate?batchSize=1..10000`, the gateway creates a new UUID for each workflow and sends it as `Idempotency-Key` to `catalog-service`, `inventory-service`, and `order-service` in sequence (not `payment-service`). The caller’s `Idempotency-Key` is not forwarded, so caller retries get a new downstream batch key and end-to-end idempotency is not guaranteed. Responses include `200`, `400`, `502`, `503`, `504`, or `500`.

<!-- /coderabbit-ai-generated:v1 -->
- **Root / Health**: `HomeController` redirects `GET /` (`307`) to `swagger-ui.html`. Exposed Actuator endpoints: `health`, `info`, `metrics`, `prometheus`.
