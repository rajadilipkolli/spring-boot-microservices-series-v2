# Workflows: API Gateway

## 1. Edge Proxying Workflow
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:58512786aa6e7f0cb928ba6f8387f32f692e47c79c4409d3d515ccea01a96c9d -->

1. Client sends HTTP request to `api-gateway` (`:8765`).
2. `ObservabilityWebFilter` assigns/propagates `X-Trace-Id`.
3. `GatewaySecurityAutoConfiguration` enforces the active security chain: with a `ReactiveJwtDecoder`, it validates JWTs on non-public routes; without one, the default chain denies every exchange except `GET` liveness/readiness probes (unless `app.security.permit-all-when-unconfigured=true`, which permits all exchanges).
4. When `app.multitenancy.enabled=true` (the default), `TenantWebFilter` validates the `tenant_id` claim (`400` if missing on an authenticated JWT) and replaces `X-Tenant-Id`. When disabled, the gateway skips this filter step.
5. Route filters apply `TokenRelay=`, plus Redis `RequestRateLimiter` (`order-service`), `CircuitBreaker` + fallback (`inventory-service`), or `GET` `Retry` (`catalog-service`).
6. Request is forwarded downstream and response returned to caller.

<!-- /coderabbit-ai-generated:v1 -->

## 2. Inventory Fallback Workflow
1. Request to `/inventory-service/**` fails or circuit breaker is open.
2. Gateway forwards internally to `/fallback/api/inventory` (`GatewayInventoryFallback`).
3. Returns HTTP `503` with RFC 7807 `ProblemDetail` (`urn:problem-type:inventory-service-unavailable`).

## 3. Mock Data Generation Workflow (`POST /api/v1/generate`)
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d6dcd87516dcef7454998ed1879026eddd124e867a86c27a3c18bd5089a2d0f4 -->

1. `GenerateController` requires the caller's `Idempotency-Key` header and accepts an optional `batchSize` (`1..10000`).
2. `GenerationOrchestrator` creates a workflow UUID and executes `AbstractMicroserviceGenerationStep` sequentially for `catalog-service`, `inventory-service`, and `order-service` via `MicroserviceClient`.
3. Returns `GenerationResponse` with `serviceResponses` as a `Map<String, String>`: each service ID maps to a response body string or an error message string (HTTP `200`, `400`, `502`, `503`, `504`, or `500`).

<!-- /coderabbit-ai-generated:v1 -->
