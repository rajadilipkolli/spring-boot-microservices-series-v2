# ER Diagram: Catalog Service

```mermaid
erDiagram
    PRODUCTS {
        bigint id PK
        string product_code
        string tenant_id
        boolean deleted
    }
    OUTBOX_EVENTS {
        bigint id PK
        string tenant_id
        string status
        jsonb payload
    }
    PRODUCT_CACHE_GENERATION {
        bigint id PK
        bigint generation
    }
```

> Note: Column list is intentionally minimal and focuses on key RLS/outbox/cache entities verified from migrations `01`–`09`. `outbox_events` keeps `ENABLE ROW LEVEL SECURITY` with `NO FORCE ROW LEVEL SECURITY` (`09-allow-owner-outbox-rls.sql`).
