# Business Rules: API Gateway

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f55d6f5994bae8a1004e335fc80facb38d0c2cfb698726913e1e5b55435d6fef -->

- **GW-BR-001 (JWT Enforcement)**: In the JWT-enabled chain (`GatewaySecurityAutoConfiguration` with a `ReactiveJwtDecoder`), all gateway exchanges require a valid JWT bearer token except explicitly exempted public paths (`/actuator/**`, `/*-service/actuator/health`, `/*-service/actuator/health/**`, `/*-service/actuator/info`, `/v3/api-docs/**`, `/*-service/v3/api-docs/**`, `/*-service/v3/api-docs`, `/swagger-ui/**`, `/swagger-ui.html`, `/webjars/**`, `/fallback/**`, and `/`). Without a `ReactiveJwtDecoder`, the default chain permits only `GET` requests to `/actuator/health/liveness` and `/actuator/health/readiness` and denies every other exchange (including `/actuator/health` itself); if `app.security.permit-all-when-unconfigured=true`, the no-decoder chain instead permits every exchange.
- **GW-BR-002 (Tenant Claim Enforcement)**: When `app.multitenancy.enabled=true` (the default), `TenantWebFilter` (`microservices-common`) extracts the `tenant_id` claim from authenticated JWTs, rejects authenticated requests missing the claim with `400`, and overwrites `X-Tenant-Id` before forwarding downstream. When disabled, this filter is absent and does not validate the claim or replace the header.
- **GW-BR-003 (Trace Correlation)**: `ObservabilityWebFilter` propagates `X-Trace-Id` across incoming and outgoing reactive exchanges.
- **GW-BR-004 (Inventory Fallback)**: When the `inventory-service` circuit breaker opens or trips, requests are forwarded to `/fallback/api/inventory` (`GatewayInventoryFallback`), returning RFC 7807 `ProblemDetail` with HTTP `503`.
- **GW-BR-005 (Mock Generation Sequence)**: `GenerationOrchestrator` invokes `catalog-service`, `inventory-service`, and `order-service` sequentially (not `payment-service`) for `batchSize` in `1..10000`.
- **GW-BR-006 (Generation Idempotency Key)**: For `POST /api/v1/generate`, the gateway generates a new UUID per workflow and sends it as `Idempotency-Key` downstream; it does not forward the caller's `Idempotency-Key`.

<!-- /coderabbit-ai-generated:v1 -->
