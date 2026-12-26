# State Diagram: Payment Service

DLT record lifecycle (`payment.dlt_records`):

```mermaid
stateDiagram-v2
    [*] --> PENDING : exhausted retries or non-retryable exception (CustomerNotFoundException, OperationConflictException, IllegalArgumentException)
    PENDING --> REPLAYED : POST /{id}/replay (Kafka ack)
    PENDING --> PENDING : replay failed / timeout
    PENDING --> QUARANTINED : POST /{id}/quarantine
    REPLAYED --> REPLAYED : POST /{id}/replay (publishes again)
    QUARANTINED --> REPLAYED : POST /{id}/replay (publishes again)
    REPLAYED --> QUARANTINED : POST /{id}/quarantine
```

> Note: `DltRecordService` does not check current status before replay or quarantine, so both operations can be invoked on `REPLAYED` and `QUARANTINED` records as well as `PENDING`.
