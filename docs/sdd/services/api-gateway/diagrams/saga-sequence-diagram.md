# Saga / Orchestration Sequence Diagram: API Gateway

`api-gateway` does not participate in Kafka sagas. It performs a sequential HTTP orchestration for `POST /api/v1/generate`:

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e4c968c9f0a45dd5690362382eff927b5191ad9f6d8f2abc098636fad716b19d -->

```mermaid
sequenceDiagram
    participant Caller
    participant GW as GenerateController / GenerationOrchestrator
    participant Cat as catalog-service
    participant Inv as inventory-service
    participant Ord as order-service

    Caller->>GW: POST /api/v1/generate?batchSize=N (Idempotency-Key: caller-key)
    GW->>GW: Generate a separate workflow UUID for downstream Idempotency-Key
    GW->>Cat: POST /catalog-service/api/catalog/generate
    alt Catalog succeeds (within overall deadline)
        Cat-->>GW: ServiceResult
        GW->>Inv: POST /inventory-service/api/inventory/generate
        alt Inventory succeeds (within overall deadline)
            Inv-->>GW: ServiceResult
            GW->>Ord: POST /order-service/api/orders/generate
            alt Order completes within overall deadline
                Ord-->>GW: ServiceResult
            else Overall deadline expires after order call
                Ord-->>GW: Timeout (returns 504)
            end
        else Inventory fails or overall deadline expires
            Inv-->>GW: Error / Timeout (order call skipped)
        end
    else Catalog fails or overall deadline expires
        Cat-->>GW: Error / Timeout (inventory & order calls skipped)
    end
    GW-->>Caller: GenerationResponse (200 / 400 / 502 / 503 / 504 / 500)
```

<!-- /coderabbit-ai-generated:v1 -->
