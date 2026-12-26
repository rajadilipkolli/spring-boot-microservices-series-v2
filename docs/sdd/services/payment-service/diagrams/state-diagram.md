# State Diagram: Payment Service

DLT record lifecycle (`payment.dlt_records`):

```mermaid
stateDiagram-v2
    [*] --> PENDING : exhausted retries or non-retryable exception (CustomerNotFoundException, OperationConflictException, IllegalArgumentException)
    PENDING --> REPLAYED : POST /{id}/replay (Kafka ack)
    PENDING --> PENDING : replay failed / timeout
    PENDING --> QUARANTINED : POST /{id}/quarantine
```
