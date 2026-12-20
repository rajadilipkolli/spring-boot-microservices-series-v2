# Architecture: API Gateway

- **Entry Point**: `APIGatewayApplication`
- **Security**: `GatewaySecurityAutoConfiguration` (WebFlux OAuth2 Resource Server enforcing JWT on `.anyExchange().authenticated()`, with public paths for `/actuator/**`, `/*-service/actuator/health`, `/*-service/actuator/health/**`, `/*-service/actuator/info`, `/v3/api-docs/**`, `/*-service/v3/api-docs/**`, `/*-service/v3/api-docs`, `/swagger-ui/**`, `/swagger-ui.html`, `/webjars/**`, `/fallback/**`, and `/`).
- **Resilience**: `CircuitBreakerConfiguration`, `RateLimiterConfiguration`, `ResilienceConfiguration`, `RetryPolicy`, `ServiceResilience`, `WorkflowTimeoutException`.
- **Fallback**: `GatewayInventoryFallback` (`@RequestMapping` returning `503` across HTTP methods).
- **Observability**: `ObservabilityWebFilter`, `GatewayMetrics`, `SwaggerConfig`.
- **Data Generation**: `GenerateController` / `GenerateAPI` → `GenerationOrchestrator` → `AbstractMicroserviceGenerationStep` / `MicroserviceClient`.
