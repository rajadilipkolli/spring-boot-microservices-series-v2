# Integrations: Playwright E2E Suite

- **Module**: `playwright-tests` (`PW`)
- **Document Status**: `Draft`

---

## 1. System Under Test
- `retail-store-webapp` at `WEBAPP_URL` (default `http://localhost:8080`).
- Keycloak SSO login form (`#username`, `#password`, `#kc-login`).
- Downstream microservices (`api-gateway`, `catalog-service`, `inventory-service`, `order-service`, `payment-service`, `postgresql`, `kafka`, `redis`) running in Docker Compose.

## 2. CI Pipeline Integrations
- **GitHub Actions — `.github/workflows/end-to-end-tests.yml`**: Runs `npm ci`, `npx playwright install --with-deps chromium`, and `npx playwright test` directly against the already-running Docker Compose stack (including `retail-store-webapp`), then uploads `playwright-report/` and `test-results/`.
- **GitHub Actions — `.github/workflows/playwright-e2e.yml`**: Standalone workflow triggered by `workflow_dispatch` or `workflow_run` after `"End-to-End Tests (Manual)"`.
- **CircleCI — `.circleci/config.yml`**: Runs `Run Playwright UI E2E Tests` inside the `e2e-tests` job right before `Tear Down Services`, and archives `playwright-tests/playwright-report` via `store_artifacts`.
