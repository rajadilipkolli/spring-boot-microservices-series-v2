# Playwright E2E Tests

End-to-end browser tests for `retail-store-webapp` using `@playwright/test`.

## Prerequisites
- Node.js 20+
- Running backend stack (`retail-store-webapp/docker/docker-compose.yml`)
- Running `retail-store-webapp` on `http://localhost:8080`

## 1. Start the Backend & Webapp
From the repository root:
```bash
docker compose -f retail-store-webapp/docker/docker-compose.yml up -d
./mvnw -pl retail-store-webapp spring-boot:run
```
Wait until `http://localhost:8080/actuator/health` and `http://localhost:9191/realms/retailstore` are up.

## 2. Install Playwright
```bash
cd playwright-tests
npm install
npx playwright install chromium
```

## 3. Run Tests
- **Headless (CI mode)**:
  ```bash
  npx playwright test
  ```
- **Headed (visible browser)**:
  ```bash
  npx playwright test --headed
  ```
- **Interactive UI mode**:
  ```bash
  npx playwright test --ui
  ```

## Environment Variables
- `WEBAPP_URL` (default: `http://localhost:8080`)
- `E2E_ADMIN_USER` (default: `retail`)
- `E2E_ADMIN_PASS` (default: `demo-throwaway-retail-pass`)
