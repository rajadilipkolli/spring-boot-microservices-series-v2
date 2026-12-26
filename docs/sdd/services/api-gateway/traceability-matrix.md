# Traceability Matrix: API Gateway

| Requirement | Source Classes | Tests |
| :--- | :--- | :--- |
| `GW-FR-001` / `GW-BR-001` | `ApiGatewayConfiguration`, `GatewaySecurityAutoConfiguration` | `ApiGatewayConfigurationIntegrationTest`, `GatewaySecurityAutoConfigurationTest` |
| `GW-FR-002` / `GW-BR-002` | `TenantWebFilter` (`microservices-common`), `GatewaySecurityAutoConfiguration` | `GatewaySecurityAutoConfigurationTest` |
| `GW-FR-003` / `GW-NFR-002` | `RateLimiterConfiguration` | `RateLimiterConfigurationIntegrationTest` |
| `GW-FR-004` / `GW-BR-004` | `CircuitBreakerConfiguration`, `GatewayInventoryFallback` | `GatewayInventoryFallbackTest`, `gateway_inventory_fallback.yml` (direct fallback endpoint only; circuit-breaker-triggered route-failure forwarding is unverified) |
| `GW-FR-005` | `ApiGatewayConfiguration`, `RetryPolicy` | `ApiGatewayConfigurationIntegrationTest` |
| `GW-FR-006` / `GW-BR-005` / `GW-BR-006` | `GenerateController`, `GenerationOrchestrator`, `MicroserviceClient` | `GenerateControllerIntegrationTest`, `GenerationServiceUnitTest`, `gateway_generate_missing_idempotency_key.yml` |
| `GW-BR-003` / `GW-NFR-003` | `ObservabilityWebFilter`, `GatewayMetrics` | `ObservabilityWebFilterIntegrationTest` |
| `GW-NFR-004` | `SwaggerConfig`, `HomeController` | `SwaggerConfigIntegrationTest`, `gateway_root_redirect.yml` |
