# API Contracts: API Gateway

- **Downstream Routes**: `/catalog-service/**`, `/inventory-service/**`, `/order-service/**`, `/payment-service/**` (all apply `TokenRelay=`; `order-service` adds Redis `RequestRateLimiter`, `inventory-service` adds `CircuitBreaker` forwarding to `/fallback/api/inventory`, `catalog-service` adds `GET` `Retry`). `TenantWebFilter` (`microservices-common`) enforces the JWT `tenant_id` claim (`400` if missing on authenticated JWTs) and replaces `X-Tenant-Id`. `ObservabilityWebFilter` propagates `X-Trace-Id`.
- **Fallback**: `/fallback/api/inventory` (`""`, `"/"`, `"/{id}"`) returns RFC `ProblemDetail` (`503`, `title: "Inventory Service Unavailable"`, `type: urn:problem-type:inventory-service-unavailable`).
- **Generation**: `POST /api/v1/generate?batchSize=1..10000` forwards `Idempotency-Key` sequentially to `catalog-service`, `inventory-service`, and `order-service` (not `payment-service`). Returns `200`, `400`, `502`, `503`, `504`, or `500`.
- **Root / Health**: `HomeController` redirects `GET /` (`307`) to `swagger-ui.html`. Exposed Actuator endpoints: `health`, `info`, `metrics`, `prometheus`.
