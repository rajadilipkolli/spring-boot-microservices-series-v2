# Non-Functional Requirements: API Gateway

- **GW-NFR-001 (Security)**: JWT bearer authentication enforced via `GatewaySecurityAutoConfiguration`; `tenant_id` claim required and propagated by `TenantWebFilter`.
- **GW-NFR-002 (Resilience)**: Circuit breaker (`CircuitBreakerConfiguration`), retry (`RetryPolicy`), and Redis rate limiting (`RateLimiterConfiguration`) isolate downstream failures.
- **GW-NFR-003 (Observability)**: `ObservabilityWebFilter` propagates `X-Trace-Id`; `GatewayMetrics` exposes Micrometer/Prometheus metrics.
- **GW-NFR-004 (Documentation)**: `SwaggerConfig` aggregates OpenAPI docs; `HomeController` redirects `GET /` (`307`) to `swagger-ui.html`.
- **GW-NFR-005 (Native Image Readiness)**: Reachability hints maintained at `META-INF/native-image/com.example.microservices/api-gateway-additional-hints/reachability-metadata.json`.
- **GW-NFR-006 (Error Semantics)**: `GlobalExceptionHandler` and `GatewayInventoryFallback` return consistent RFC 7807 `ProblemDetail` payloads.
