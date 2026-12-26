# Business Rules: Playwright E2E Suite

- **PW-BR-001 (Real Browser Verification)**: Tests execute against the live stack using Chromium (`@playwright/test`), asserting UI behavior, redirects, HTTP status codes, and response contracts from the user perspective.
- **PW-BR-002 (Multi-Tenancy & RBAC Assertions)**: E2E scenarios verify Keycloak SSO, role-based access control, tenant onboarding, and bulk user reassignment (the reassigned-user check only confirms `/products` returns HTTP 200; it does not directly verify PostgreSQL RLS isolation).
- **PW-BR-003 (No Application Logic)**: `playwright-tests` owns only test specs (`tests/retailstore.spec.ts`), Playwright configuration (`playwright.config.ts`), and runner documentation; it must not contain application source code.
