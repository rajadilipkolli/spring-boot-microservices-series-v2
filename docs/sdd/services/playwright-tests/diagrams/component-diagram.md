# Component Diagram: Playwright E2E Suite

```mermaid
flowchart LR
    Runner["@playwright/test CLI"] --> Config["playwright.config.ts"]
    Config --> Spec["tests/retailstore.spec.ts"]
    Spec --> Browser["Chromium Browser"]
    Browser --> Web["retail-store-webapp"]
    Web --> KC["Keycloak SSO"]
    Web --> GW["api-gateway"]
```
