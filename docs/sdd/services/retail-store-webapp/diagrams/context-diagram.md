# Context Diagram: Retail Store Webapp

```mermaid
flowchart LR
    Shopper["Shopper / Admin Browser"] --> Webapp["retail-store-webapp (:8080)"]
    Webapp -->|"OIDC + Admin API"| Keycloak["Keycloak (:9191)"]
    Webapp -->|"REST + Bearer JWT + X-Tenant-Id"| Gateway["api-gateway"]
    Gateway --> Catalog["catalog-service"]
    Gateway --> Inventory["inventory-service"]
    Gateway --> Order["order-service"]
    Gateway --> Payment["payment-service"]
```
