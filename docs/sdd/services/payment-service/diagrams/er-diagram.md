# ER Diagram: Payment Service

```mermaid
erDiagram
    CUSTOMERS {
        bigint id PK
        string email
        string tenant_id
        numeric amount_available
        numeric amount_reserved
        boolean deleted
    }
    PAYMENT_OPERATIONS {
        bigint id PK
        string tenant_id
        string status
    }
    LEDGER_ENTRIES {
        bigint id PK
        bigint operation_id FK
        string tenant_id
    }
    OUTBOX_EVENTS {
        bigint id PK
        string tenant_id
        string status
    }
    PROCESSED_MESSAGES {
        string message_key PK
        string status
        string result
        timestamptz created_at
        timestamptz expires_at
    }
    DLT_RECORDS {
        bigint id PK
        string status
        string tenant_id
        int retry_count
    }
    PAYMENT_OPERATIONS ||--o{ LEDGER_ENTRIES : records
```

> Note: Schema lives in `payment`. `payment.outbox_events` keeps `ENABLE ROW LEVEL SECURITY` with `NO FORCE ROW LEVEL SECURITY` (`13-allow-owner-outbox-rls.sql`).
