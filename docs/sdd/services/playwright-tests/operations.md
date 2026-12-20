# Operations: Playwright E2E Suite

- **Module**: `playwright-tests` (`PW`)
- **Document Status**: `Draft`

---

## 1. Environment Variables
| Variable | Default | Purpose |
| :--- | :--- | :--- |
| `WEBAPP_URL` | `http://localhost:8080` | Base URL for `retail-store-webapp`. |
| `E2E_ADMIN_USER` | `retail` | Admin username for onboarding/reassignment tests. |
| `E2E_ADMIN_PASS` | `demo-throwaway-retail-pass` | Admin password for Keycloak SSO login. |
| `CI` | unset | Enables `retries: 1` when set. |

## 2. Local Commands
```bash
cd playwright-tests
npm install
npx playwright install chromium
npx playwright test           # headless
npx playwright test --headed  # visible browser
npx playwright test --ui      # interactive UI runner
```

## 3. Artifacts & Reports
- HTML report: `playwright-tests/playwright-report/`
- Failure traces, screenshots, and videos: `playwright-tests/test-results/`
