# Context Diagram: API Gateway

```mermaid
flowchart LR
    Clients["retail-store-webapp / API Clients"] --> GW["api-gateway (:8765)"]
    GW -->|"JWT Validate"| KC["Keycloak"]
    GW --> Cat["catalog-service"]
    GW --> Inv["inventory-service"]
    GW --> Ord["order-service"]
    GW --> Pay["payment-service"]
```
