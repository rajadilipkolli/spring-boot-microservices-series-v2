# Saga Sequence Diagram: Retail Store Webapp

`retail-store-webapp` does not participate in Kafka sagas directly. It coordinates synchronous HTTP checkout calls through `api-gateway`:

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fec24b38d82f0576f5c268950708cec285afa40847c9bdc6dc888406d57cdd79 -->

```mermaid
sequenceDiagram
    participant Browser
    participant Web as retail-store-webapp
    participant GW as api-gateway
    participant Ord as order-service

    Browser->>Web: POST /api/orders (checkout JSON)
    Web->>GW: POST /order-service/api/orders (Bearer + X-Tenant-Id)
    GW->>Ord: Forward order creation
    Ord-->>GW: Order response
    GW-->>Web: Order response
    Web-->>Browser: OrderConfirmationDTO (JSON)
    Browser->>Web: GET /orders/{orderId} (navigate using JSON orderId)
    Web-->>Browser: Render order_details (HTML)
```

<!-- /coderabbit-ai-generated:v1 -->
