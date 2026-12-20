# Structural Architecture Specification: Playwright E2E Suite

- **Module**: `playwright-tests` (`PW`)
- **Document Status**: `Draft`

---

## 1. Directory Layout

```text
playwright-tests/
├── package.json              # @playwright/test ^1.50.0 and npm scripts (test, test:headed)
├── playwright.config.ts      # Timeouts, single-worker config, reporters, trace/video settings
├── README.md                 # Local setup and execution instructions
└── tests/
    └── retailstore.spec.ts   # End-to-end browser scenarios
```

## 2. Configuration (`playwright.config.ts`)
- **Test Directory**: `./tests`
- **Timeouts**: `timeout: 60_000` ms per test; `expect.timeout: 15_000` ms.
- **Parallelism**: `fullyParallel: false`, `workers: 1` (sequential execution to keep shared Keycloak/DB state predictable).
- **Retries**: `1` in CI (`process.env.CI`), `0` locally.
- **Reporters**: `list` + `html` (`open: 'never'`).
- **Artifacts**: `trace: 'on-first-retry'`, `screenshot: 'only-on-failure'`, `video: 'retain-on-failure'`.
- **Base URL**: `process.env.WEBAPP_URL || 'http://localhost:8080'`.
