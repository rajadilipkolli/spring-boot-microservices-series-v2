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
        uuid id PK
        string tenant_id
        string status
        jsonb payload
    }
    PRODUCT_CACHE_GENERATION {
        Long id PK
        string generation
    }
```

> Note: Column list is intentionally minimal and focuses on key RLS/outbox/cache entities. Entity field types reflect the Java domain model (`OutboxEvent.id` is `UUID`; `ProductCacheGeneration.id` is `Long`; `ProductCacheGeneration.generation` is `String`). `outbox_events` keeps `ENABLE ROW LEVEL SECURITY` with `NO FORCE ROW LEVEL SECURITY` (`09-allow-owner-outbox-rls.sql`).
