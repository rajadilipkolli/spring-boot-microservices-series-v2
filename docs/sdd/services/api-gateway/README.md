# API Gateway (`api-gateway`) Specification Overview

- **Service Name**: `api-gateway`
- **Service Prefix**: `GW`
- **Specification Version**: `1.0.0`
- **Specification Status**: `Draft`
- **Repository Location**: `api-gateway/`
- **Default Port**: `8765`

## 1. Service Mission
Edge reactive gateway built on **Spring Cloud Gateway (WebFlux)**. Routes requests to downstream microservices (`catalog-service`, `inventory-service`, `order-service`, `payment-service`), enforces JWT authentication (`GatewaySecurityAutoConfiguration`), applies resilience policies (circuit breakers, rate limiters, retries), provides fallback responses (`GatewayInventoryFallback`), and orchestrates cross-service mock data generation (`GenerateController`, `GenerationOrchestrator`).

## 2. Specification Index
- [Architecture](architecture.md) — Reactive filter pipeline, resilience, and key classes.
- [API Contracts](api-contracts.md) — Gateway routes, fallback handling, and generation endpoints.
- [Context Diagram](diagrams/context-diagram.md) — Edge routing topology.
