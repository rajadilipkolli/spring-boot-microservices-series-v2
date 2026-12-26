# Workflows: API Gateway

## 1. Edge Proxying Workflow
1. Client sends HTTP request to `api-gateway` (`:8765`).
2. `ObservabilityWebFilter` assigns/propagates `X-Trace-Id`.
3. `GatewaySecurityAutoConfiguration` validates JWT on non-public routes.
4. `TenantWebFilter` validates `tenant_id` claim (`400` if missing on authenticated JWT) and replaces `X-Tenant-Id`.
5. Route filters apply `TokenRelay=`, plus Redis `RequestRateLimiter` (`order-service`), `CircuitBreaker` + fallback (`inventory-service`), or `GET` `Retry` (`catalog-service`).
6. Request is forwarded downstream and response returned to caller.

## 2. Inventory Fallback Workflow
1. Request to `/inventory-service/**` fails or circuit breaker is open.
2. Gateway forwards internally to `/fallback/api/inventory` (`GatewayInventoryFallback`).
3. Returns HTTP `503` with RFC 7807 `ProblemDetail` (`urn:problem-type:inventory-service-unavailable`).

## 3. Mock Data Generation Workflow (`POST /api/v1/generate`)
1. `GenerateController` accepts `batchSize` (`1..10000`).
2. `GenerationOrchestrator` creates a workflow UUID and executes `AbstractMicroserviceGenerationStep` sequentially for `catalog-service`, `inventory-service`, and `order-service` via `MicroserviceClient`.
3. Returns `GenerationResponse` containing per-service `ServiceResult` entries (HTTP `200`, `400`, `502`, `503`, `504`, or `500`).
