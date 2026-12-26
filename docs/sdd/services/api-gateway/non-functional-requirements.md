# Non-Functional Requirements: API Gateway

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2fe3accb4020f536b59a689115f4502e17c19c1c948cda41af7d8c108ca38a2d -->

- **GW-NFR-001 (Security)**: JWT bearer authentication enforced via `GatewaySecurityAutoConfiguration`; `TenantWebFilter` requires the JWT `tenant_id` claim and propagates it when `app.multitenancy.enabled=true` (the default).
- **GW-NFR-002 (Resilience)**: Circuit breaker (`CircuitBreakerConfiguration`), retry (`RetryPolicy`), and Redis rate limiting (`RateLimiterConfiguration`) isolate downstream failures.
- **GW-NFR-003 (Observability)**: `ObservabilityWebFilter` propagates `X-Trace-Id`; `GatewayMetrics` exposes Micrometer/Prometheus metrics.
- **GW-NFR-004 (Documentation)**: `SwaggerConfig` aggregates OpenAPI docs; `HomeController` redirects `GET /` (`307`) to `swagger-ui.html`.
- **GW-NFR-005 (Native Image Readiness)**: Reachability hints maintained at `META-INF/native-image/com.example.microservices/api-gateway-additional-hints/reachability-metadata.json`.
- **GW-NFR-006 (Error Semantics)**: Generation errors use `GenerationResponse`, including the validation and downstream failures handled by `GlobalExceptionHandler`. As a tenant-validation exception, when an authenticated JWT lacks `tenant_id`, `TenantWebFilter` returns HTTP `400` with `application/problem+json` before the generation handler runs (not a `GenerationResponse`), so clients should inspect `Content-Type` before parsing. The inventory route fallback (`GatewayInventoryFallback`) returns HTTP `503` with RFC 7807 `ProblemDetail`.

<!-- /coderabbit-ai-generated:v1 -->
