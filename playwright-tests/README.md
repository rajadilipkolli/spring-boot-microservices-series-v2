# Playwright E2E Tests

End-to-end browser tests for `retail-store-webapp` using `@playwright/test`.

## Prerequisites
- Node.js 20+
- JDK 25+
- Running backend stack (`retail-store-webapp/docker/docker-compose.yml`)
- Running `retail-store-webapp` on `http://localhost:8080`

## 1. Start the Backend & Webapp
From the repository root:
```bash
docker compose -f retail-store-webapp/docker/docker-compose.yml up -d
./mvnw -pl retail-store-webapp spring-boot:run
```
*(On Windows Command Prompt or PowerShell: `mvnw.cmd -pl retail-store-webapp spring-boot:run`)*
Wait until the Terraform provisioning service completes successfully and `http://localhost:8080/actuator/health` and `http://localhost:9191/realms/retailstore` are up.

## 2. Install Playwright
```bash
cd playwright-tests
npm install
npx playwright install chromium
```
*(On Linux/CI, include OS browser dependencies: `npx playwright install --with-deps chromium`.)*

## 3. Run Tests
- **Headless (CI mode)**:
  ```bash
  npx playwright test
  ```
  *(or `npm test`)*
- **Headed (visible browser)**:
  ```bash
  npx playwright test --headed
  ```
  *(or `npm run test:headed`)*
- **Interactive UI mode**:
  ```bash
  npx playwright test --ui
  ```

By default (`playwright.config.ts`), tests run sequentially (`workers: 1`, `120s` test timeout, `15s` assertion timeout) with `list`, `html`, and `junit` (`test-results/junit.xml`) reporters and retain traces, screenshots, and videos on failure.

## Environment Variables
- `WEBAPP_URL` (default: `http://localhost:8080`)
- `E2E_ADMIN_USER` (default: `retail`)
- `E2E_ADMIN_PASS` (default: `demo-throwaway-retail-pass`)
- `E2E_KEYCLOAK_ISSUER` (default: `http://localhost:9191/realms/retailstore`)
- `E2E_GATEWAY_URL` (default: `http://localhost:8765`)
- `OAUTH2_CLIENT_SECRET` (use the same value as the backend stack if overriding its demo default)
- `PLAYWRIGHT_IGNORE_HTTPS_ERRORS` (default: `false`; set to `true` to ignore TLS certificate errors against HTTPS environments)

The admin flow uses the Keycloak issuer and gateway to create the admin's customer record in its assigned tenant if the record does not already exist.
