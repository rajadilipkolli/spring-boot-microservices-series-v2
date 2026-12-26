# Component Diagram: API Gateway

```mermaid
flowchart LR
    Client["Client / retail-store-webapp"] --> Obs["ObservabilityWebFilter"]
    Obs --> Sec["GatewaySecurityAutoConfiguration"]
    Sec --> Tenant["TenantWebFilter (microservices-common)"]
    Tenant --> Router["Spring Cloud Gateway Routes"]
    Router -->|TokenRelay + GET Retry| Cat["catalog-service"]
    Router -->|TokenRelay + CircuitBreaker| Inv["inventory-service"]
    Router -->|TokenRelay + Redis RateLimiter| Ord["order-service"]
    Router -->|TokenRelay| Pay["payment-service"]
    Router -.->|fallback| Fb["GatewayInventoryFallback (503)"]
    Tenant --> GenCtrl["GenerateController"]
    GenCtrl --> GenOrch["GenerationOrchestrator"]
    GenOrch --> MsClient["MicroserviceClient"]
```
