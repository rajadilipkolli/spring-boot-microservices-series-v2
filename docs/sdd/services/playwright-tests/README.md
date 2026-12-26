# Playwright E2E Suite (`playwright-tests`) Specification Overview

- **Module Name**: `playwright-tests`
- **Module Prefix**: `PW`
- **Specification Version**: `1.0.0`
- **Specification Status**: `Draft`
- **Owner / Team**: Commerce Platform Squad
- **Repository Location**: `playwright-tests/`

---

## 1. Mission and Purpose

`playwright-tests` is the browser-based end-to-end (E2E) verification suite for `retail-store-webapp` and the downstream microservices stack. Built with **@playwright/test** and **Chromium**, it exercises real user and administrator journeys across Keycloak SSO, multi-tenancy (PostgreSQL RLS), RBAC, catalog, cart, order checkout, tenant onboarding, and bulk user reassignment.

### Key Ownership Boundaries
- **In-Scope / Owned**:
  - Browser E2E test specs (`tests/retailstore.spec.ts`), Playwright config (`playwright.config.ts`), and local runner docs (`README.md`).
  - Asserting UI behavior, redirects, HTTP status codes, and API response contracts from the browser perspective.
- **Out-of-Scope / Not Owned**:
  - Application source code, service unit/integration tests, and Docker Compose definitions.

---

## 2. Specification Navigation Index

| Document | Topic | Description |
| :--- | :--- | :--- |
| [Architecture](architecture.md) | Suite Structure | Directory layout, Playwright configuration, and execution model. |
| [API Contracts](api-contracts.md) | API Surface | N/A — browser test suite with no exposed APIs. |
| [Domain Model](domain-model.md) | Domain | N/A — exercises `retail-store-webapp` models via browser. |
| [Data Model](data-model.md) | Persistence | N/A — no database or schema owned. |
| [Business Rules](business-rules.md) | Rules (`PW-BR-001`–`PW-BR-003`) | Real-browser, multi-tenancy, and RBAC test rules. |
| [Functional Requirements](functional-requirements.md) | Requirements (`PW-FR-001`–`PW-FR-006`) | Covered browser E2E scenarios and assertions. |
| [Non-Functional Requirements](non-functional-requirements.md) | Quality (`PW-NFR-001`–`PW-NFR-003`) | CI repeatability, diagnostics, and determinism. |
| [Workflows](workflows.md) | E2E Journeys | Step-by-step flows for anonymous, shopper, and admin tests. |
| [Integrations](integrations.md) | System Under Test & CI | Target services, GitHub Actions, and CircleCI wiring. |
| [Operations](operations.md) | Running & Artifacts | Environment variables, local commands, reports, and traces. |
| [Testing](testing.md) | Verification Inventory | Test cases, assertions, and retry/timeout settings. |
| [Traceability Matrix](traceability-matrix.md) | Traceability | Maps each `PW-FR` to `retailstore.spec.ts` and `WEB-FR` IDs. |
| [Open Questions](open-questions.md) | Open Issues | Known gaps and improvement proposals (`PW-Q`). |
| [Context Diagram](diagrams/context-diagram.md) | Diagram | Mermaid context diagram of Playwright interacting with the stack. |
| [Component Diagram](diagrams/component-diagram.md) | Diagram | Test runner, config, spec, and browser components. |
| [ER Diagram](diagrams/er-diagram.md) | Diagram | N/A — no relational schema. |
| [Saga Sequence Diagram](diagrams/saga-sequence-diagram.md) | Diagram | N/A — no Kafka saga participation. |
| [State Diagram](diagrams/state-diagram.md) | Diagram | N/A — no persisted state machine. |

---

## 3. Change Log

### [1.0.0] - 2026-12-20
- **Baseline Release**: Reverse-engineered specification from `playwright-tests/` and CI workflows (`.github/workflows/end-to-end-tests.yml`, `.github/workflows/playwright-e2e.yml`, `.circleci/config.yml`).
