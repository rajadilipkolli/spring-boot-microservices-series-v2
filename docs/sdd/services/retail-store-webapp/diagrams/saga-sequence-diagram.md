# Saga Sequence Diagram: Retail Store Webapp

`retail-store-webapp` does not participate in Kafka sagas directly. It coordinates synchronous HTTP checkout calls through `api-gateway`:

```mermaid
sequenceDiagram
    participant Browser
    participant Web as retail-store-webapp
    participant GW as api-gateway
    participant Ord as order-service

    Browser->>Web: Submit checkout
    Web->>GW: POST /order-service/api/orders (Bearer + X-Tenant-Id)
    GW->>Ord: Forward order creation
    Ord-->>GW: Order response
    GW-->>Web: Order response
    Web-->>Browser: Render confirmation
```
