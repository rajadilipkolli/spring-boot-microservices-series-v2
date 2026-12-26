# Non-Functional Requirements: Playwright E2E Suite

- **PW-NFR-001 (Repeatability & CI Integration)**: Configured for headless Chromium execution in GitHub Actions (`.github/workflows/end-to-end-tests.yml`, `.github/workflows/playwright-e2e.yml`) and CircleCI (`.circleci/config.yml`).
- **PW-NFR-002 (Diagnostics)**: Produces Playwright HTML reports and traces on failure to aid debugging (`playwright.config.ts`).
- **PW-NFR-003 (Determinism)**: Uses explicit timeouts and retries configured in `playwright.config.ts` to minimize flaky failures.
