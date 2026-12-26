# Testing: API Gateway

## Test Inventory
- **Unit Tests**:
  - `GatewaySecurityAutoConfigurationTest`
  - `GatewayInventoryFallbackTest`
  - `GenerationServiceUnitTest`
- **Integration Tests (Testcontainers / WireMock)**:
  - `APIGatewayApplicationIntegrationTest`
  - `ApiGatewayConfigurationIntegrationTest`
  - `RateLimiterConfigurationIntegrationTest`
  - `SwaggerConfigIntegrationTest`
  - `WebFluxConfigIntegrationTest`
  - `ObservabilityWebFilterIntegrationTest`
  - `GenerateControllerIntegrationTest`
  - Support classes: `AbstractIntegrationTest`, `ContainerConfig`, `TestAPIGatewayApplication`
- **Contract Tests (Spring Cloud Contract)**:
  - `BaseContractTest`, `DirectHandlerBaseContractTest`
  - Contracts under `src/test/resources/contracts/retail-store-webapp/`:
    - `customers_by_name.yml`
    - `gateway_generate_missing_idempotency_key.yml`
    - `gateway_inventory_fallback.yml`
    - `gateway_root_redirect.yml`
    - `inventory_list.yml`
    - `orders_create.yml`
    - `products_list.yml`
