# Context Diagram: Playwright E2E Suite

```mermaid
flowchart LR
    CI["GitHub Actions / CircleCI / Local Dev"] --> PW["playwright-tests (Chromium)"]
    PW -->|"HTTP / DOM / Assertions"| Webapp["retail-store-webapp (:8080)"]
    PW -->|"SSO Login Form"| Keycloak["Keycloak (:9191)"]
    Webapp --> Gateway["api-gateway"]
    Gateway --> Services["catalog / inventory / order / payment"]
```
