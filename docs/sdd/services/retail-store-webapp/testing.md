# Testing & Verification: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

## 1. Unit Tests
- `UserRegistrationServiceTest` — Self-registration, tenant onboarding, `client_credentials` vs admin client selection, immutable-ID compensation (`400`/`401`/`409`), tenant mismatch rejection (`409`), resumable same-tenant onboarding, single & bulk reassignment partial failures.
- `KeycloakRegistrationServiceTest` — Keycloak Admin Client calls.
- `SecurityConfigTest`, `SecurityHelperTest`, `GlobalExceptionHandlerTest`.
- `CartServiceTest`, `OrderServiceTest`, `CustomerResponseTest`, `CreateOrderRequestTest`.
- `ProductControllerTest`, `OrderControllerTest`, `InventoryControllerTest`, `LoginControllerTest`, `RegistrationControllerTest`.

## 2. Integration Tests (Testcontainers Keycloak + WireMock)
- `ApplicationIntegrationTest` — Spring context bootstrap.
- `ProductControllerIT` — Authenticated product listing, admin product creation, admin-only Create Product form visibility.
- `DownstreamTokenPropagationIT` — Verifies `Bearer` + `X-Tenant-Id` propagation for orders/customers/inventory/catalog and anonymous `/api/products` redirect (`302`) with `0` downstream calls.
- `TenantOnboardingControllerIT` — Onboarding (`201`), RBAC (`403`), missing-user reassignment (`404`), user search (`200`), and bulk reassignment (`200`).
- `RegistrationControllerIT`, `CartControllerIT`, `OrderControllerIT`.

## 3. End-to-End Tests (`playwright-tests/`)
- Spec: [retailstore.spec.ts](../../../playwright-tests/tests/retailstore.spec.ts)
- SDD: [playwright-e2e-spec.md](../../playwright-e2e-spec.md)
- CI: `.github/workflows/end-to-end-tests.yml` and `.circleci/config.yml` (run after API E2E tests against the Docker-started `retail-store-webapp`).
