# Non-Functional Requirements: Playwright E2E Suite

- **PW-NFR-001 (Repeatability & CI Integration)**: Configured for headless Chromium execution in GitHub Actions (`.github/workflows/end-to-end-tests.yml`, `.github/workflows/playwright-e2e.yml`) and CircleCI (`.circleci/config.yml`).
- **PW-NFR-002 (Diagnostics)**: Produces Playwright HTML reports, screenshots, and videos on failure (`playwright.config.ts`). Because `trace` is set to `'on-first-retry'` while `retries` is `0`, no trace is recorded on default failed runs unless `--retries` or `--trace` is overridden.
- **PW-NFR-003 (Determinism)**: Uses explicit timeouts configured in `playwright.config.ts`. Retries are disabled (`retries: 0`, including in CI) and therefore do not reduce flaky failures.
