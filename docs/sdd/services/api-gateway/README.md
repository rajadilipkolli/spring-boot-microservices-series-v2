# API Gateway (`api-gateway`) Specification Overview

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:97a4210a6e4aea926560f2aa3aac51c1773ec30d7b9a9effd3bb68b5fab0ad25 -->

- **Service Name**: `api-gateway`
- **Service Prefix**: `GW`
- **Specification Version**: `1.1.1`
- **Specification Status**: `Approved`
- **Owner / Team**: Commerce Platform Squad
- **Repository Location**: `api-gateway/`
- **Default Port**: `8765`

---

<!-- /coderabbit-ai-generated:v1 -->

## 1. Service Mission and Purpose

The **API Gateway** is the reactive edge gateway built on **Spring Cloud Gateway (WebFlux)**. It routes external and BFF traffic to downstream microservices (`catalog-service`, `inventory-service`, `order-service`, `payment-service`), enforces JWT authentication (`GatewaySecurityAutoConfiguration`), validates and propagates tenant context (`TenantWebFilter` from `microservices-common`), applies resilience policies (circuit breakers, Redis-backed rate limiters, retries), provides fallback responses (`GatewayInventoryFallback`), and orchestrates cross-service mock data generation (`GenerateController`, `GenerationOrchestrator`).

### Key Ownership Boundaries
- **In-Scope / Owned**:
  - Edge routing and `TokenRelay=` propagation to downstream services.
  - JWT OAuth2 Resource Server enforcement and public path exemptions.
  - Edge `X-Trace-Id` correlation (`ObservabilityWebFilter`) and `X-Tenant-Id` enforcement (`TenantWebFilter`).
  - Inventory fallback responses (`503 ProblemDetail`) and Redis rate limiting for `order-service`.
  - Cross-service mock data generation orchestration (`POST /api/v1/generate`).
- **Out-of-Scope / Not Owned**:
  - Business domain state and persistence (owned by `catalog-service`, `inventory-service`, `order-service`, `payment-service`).
  - User login / OIDC authorization code flow (owned by `retail-store-webapp` and Keycloak).
  - Asynchronous Kafka event processing.

---

## 2. Specification Navigation Index

| Document | Topic | Description |
| :--- | :--- | :--- |
| [Domain Model](domain-model.md) | Models & DTOs | `GenerationResponse`, `ServiceResult`, `ServiceType`, and gateway exceptions. |
| [Functional Requirements](functional-requirements.md) | Requirements (`GW-FR-001`–`GW-FR-006`) | Edge routing, JWT enforcement, resilience, fallback, and mock generation. |
| [Business Rules](business-rules.md) | Invariants (`GW-BR-001`–`GW-BR-006`) | Auth exemptions, tenant claim enforcement, fallback behavior, and idempotency notes. |
| [API Contracts](api-contracts.md) | Routes & Endpoints | Downstream routes, fallback routes, generation endpoint, and actuator paths. |
| [Data Model](data-model.md) | Persistence | Stateless gateway (no relational database; Redis used only for rate limiting). |
| [Workflows](workflows.md) | Request & Generation Flows | Proxying, circuit breaker fallback, and mock data generation orchestration. |
| [Integrations](integrations.md) | Downstream & Infra | Downstream microservices, Keycloak JWT issuer, Redis, and observability. |
| [Architecture](architecture.md) | Structural Architecture | WebFlux filter pipeline, resilience config, and key classes. |
| [Non-Functional Requirements](non-functional-requirements.md) | Quality Attributes (`GW-NFR-001`–`GW-NFR-006`) | Security, availability, resilience, observability, and native-image hints. |
| [Operations](operations.md) | Runtime & Operations | Actuator endpoints, configuration properties, and runtime diagnostics. |
| [Testing](testing.md) | Testing & Verification | Unit, integration, contract, and security test inventory. |
| [Traceability Matrix](traceability-matrix.md) | Requirements Traceability | Maps `GW-FR`, `GW-BR`, and `GW-NFR` to source classes and tests. |
| [Open Questions](open-questions.md) | Open Issues & Proposals | Idempotency forwarding gap and generation orchestration notes. |
| [Context Diagram](diagrams/context-diagram.md) | Diagram | Edge routing topology. |
| [Component Diagram](diagrams/component-diagram.md) | Diagram | Internal WebFlux and orchestration components. |
| [ER Diagram](diagrams/er-diagram.md) | Diagram | N/A — stateless gateway (Redis rate-limit buckets only). |
| [Saga Sequence Diagram](diagrams/saga-sequence-diagram.md) | Diagram | Sequential mock-generation orchestration across downstream services. |
| [State Diagram](diagrams/state-diagram.md) | Diagram | Circuit breaker / generation step lifecycle states. |

---

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bc35471cf6dcc34d6973e5b12e22244ade522d9f1213319479df3230e8268e63 -->

## 3. Change Log

### [1.1.1] - 2026-12-26
- **Fixed**: Clarified tenant filter configuration and the generation request and response contract.

<!-- /coderabbit-ai-generated:v1 -->

### [1.1.0] - 2026-12-26
- Expanded SDD to full service specification matching the `inventory-service` structure.
- Verified all class names, contract tests, and integration tests against `api-gateway/src/`.

### [1.0.0] - 2026-11
- Baseline SDD with architecture, API contracts, and context diagram.
