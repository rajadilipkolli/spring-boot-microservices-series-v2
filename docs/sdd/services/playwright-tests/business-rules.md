# Business Rules: Playwright E2E Suite

- **PW-BR-001 (Real Browser Verification)**: Tests execute against the live stack using Chromium (`@playwright/test`), asserting UI behavior, redirects, HTTP status codes, and response contracts from the user perspective.
- **PW-BR-002 (Multi-Tenancy & RBAC Assertions)**: E2E scenarios verify Keycloak SSO, PostgreSQL RLS isolation, role-based access control, tenant onboarding, and bulk user reassignment.
- **PW-BR-003 (No Application Logic)**: `playwright-tests` owns only test specs (`tests/retailstore.spec.ts`), Playwright configuration (`playwright.config.ts`), and runner documentation; it must not contain application source code.
