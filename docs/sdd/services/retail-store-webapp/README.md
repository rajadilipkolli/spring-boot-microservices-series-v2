# Retail Store Webapp (`retail-store-webapp`) Specification Overview

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d7444b9b0f1c0e4a027e6fa5b3bf96846cc3a1b7e465e21d4d24e9ea876ab0fe -->

- **Service Name**: `retail-store-webapp`
- **Service Prefix**: `WEB`
- **Specification Version**: `1.0.1`
- **Specification Status**: `Draft`
- **Owner / Team**: Commerce Platform Squad
- **Repository Location**: `retail-store-webapp/`
- **Default Port**: `8080`

---

<!-- /coderabbit-ai-generated:v1 -->

## 1. Service Mission and Purpose

The **Retail Store Webapp** is the server-rendered storefront and admin BFF (Backend-for-Frontend) for the platform. Built with **Spring MVC**, **Thymeleaf**, **Spring Security OAuth2 Client**, and **RestClient HTTP Interfaces**, it serves the browser UI for shoppers and administrators and proxies authenticated API calls through `api-gateway` to `catalog-service`, `inventory-service`, `order-service`, and `payment-service`.

It also integrates directly with **Keycloak** (via the Keycloak Admin Client) for self-registration, admin-driven tenant onboarding, user search, and tenant reassignment.

### Key Ownership Boundaries
- **In-Scope / Owned**:
  - Browser UI (Thymeleaf templates, static JS/CSS, strict CSP).
  - OAuth2/OIDC login (`authorization_code`), logout, and service-to-service token acquisition (`client_credentials`).
  - Session-backed shopping cart state (`CartState`, `CartItem`, `CartService`).
  - Admin tenant onboarding UI/API and user tenant reassignment UI/API.
  - Propagating `Bearer` tokens and `X-Tenant-Id` headers to `api-gateway`.
- **Out-of-Scope / Not Owned**:
  - Product catalog persistence and stock levels (owned by `catalog-service` and `inventory-service`).
  - Order persistence and saga orchestration (owned by `order-service`).
  - Customer records, balances, and payment ledger (owned by `payment-service`).
  - Edge JWT enforcement and routing (owned by `api-gateway`).

---

## 2. Specification Navigation Index

| Document | Topic | Description |
| :--- | :--- | :--- |
| [Architecture](architecture.md) | Structural Architecture | Package layout, security configuration, and technology stack. |
| [API Contracts](api-contracts.md) | REST & View Routes | All Thymeleaf view routes and JSON REST endpoints with auth rules. |
| [Domain Model](domain-model.md) | Models & DTOs | Cart models, onboarding/reassignment DTOs, and downstream client records. |
| [Functional Requirements](functional-requirements.md) | Requirements (`WEB-FR-001`–`WEB-FR-007`) | Core storefront, auth, cart, order, and admin tenant capabilities. |
| [Business Rules](business-rules.md) | Invariants (`WEB-BR-001`–`WEB-BR-007`) | Tenancy, RBAC, compensation, CSP, and decimal-precision rules. |
| [Workflows](workflows.md) | User & Admin Flows | Registration, onboarding, resume, reassignment, and checkout flows. |
| [Integrations](integrations.md) | Downstream & IdP | `RestClient` HTTP interfaces, OAuth2 grants, and Keycloak Admin API. |
| [Non-Functional Requirements](non-functional-requirements.md) | Quality Attributes (`WEB-NFR-001`–`WEB-NFR-005`) | Security, CSP, CSRF, observability, and virtual threads. |
| [Testing](testing.md) | Testing & Verification | Unit, Testcontainers IT, and Playwright E2E coverage inventory. |
| [Open Questions](open-questions.md) | Open Issues & Risks | Known cross-service limitations and follow-up proposals (`WEB-Q`). |
| [Context Diagram](diagrams/context-diagram.md) | Diagram | BFF, Keycloak, and gateway topology. |
| [Component Diagram](diagrams/component-diagram.md) | Diagram | Internal web controllers, services, and clients. |
| [ER Diagram](diagrams/er-diagram.md) | Diagram | N/A — session-backed cart, no relational database. |
| [Saga Sequence Diagram](diagrams/saga-sequence-diagram.md) | Diagram | Synchronous checkout flow through `api-gateway`. |
| [State Diagram](diagrams/state-diagram.md) | Diagram | Shopping cart (`CartState`) lifecycle. |

---

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2f598849754f4ab70d877495407d9a506cc688b1a9c920d816fa6b2889a34bba -->

## 3. Change Log

### [1.0.1] - 2026-12-26
- **Fixed**: Corrected the checkout sequence to show the JSON response and separate order details page request.

<!-- /coderabbit-ai-generated:v1 -->

### [1.0.0] - 2026-12-20
- **Baseline Release**: Reverse-engineered specification from `retail-store-webapp` source code, Testcontainers integration tests, and Playwright E2E suite.
- Documented OAuth2 `client_credentials` registration flow, tenant-onboarding `tenantId` verification, resumable same-tenant onboarding, immutable Keycloak user ID compensation, and bulk reassignment partial-failure responses.
