# Saga / Orchestration Sequence Diagram: API Gateway

`api-gateway` does not participate in Kafka sagas. It performs a sequential HTTP orchestration for `POST /api/v1/generate`:

```mermaid
sequenceDiagram
    participant Caller
    participant GW as GenerateController / GenerationOrchestrator
    participant Cat as catalog-service
    participant Inv as inventory-service
    participant Ord as order-service

    Caller->>GW: POST /api/v1/generate?batchSize=N
    GW->>GW: Generate workflow UUID (Idempotency-Key)
    GW->>Cat: POST /catalog-service/api/catalog/generate
    Cat-->>GW: ServiceResult
    GW->>Inv: POST /inventory-service/api/inventory/generate
    Inv-->>GW: ServiceResult
    GW->>Ord: POST /order-service/api/orders/generate
    Ord-->>GW: ServiceResult
    GW-->>Caller: GenerationResponse (200 / 400 / 502 / 503 / 504 / 500)
```
