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
        int id PK
        string generation
    }
```

> Note: Column list is intentionally minimal and focuses on key RLS/outbox/cache entities. `OutboxEvent.id` is `UUID`. `product_cache_generation` is a historical table retained for Liquibase checksum compatibility (`04-product-cache-generation.yaml`); active cache generation tracking uses Redis (`catalog:product:cache:generation`). `outbox_events` keeps `ENABLE ROW LEVEL SECURITY` with `NO FORCE ROW LEVEL SECURITY` (`09-allow-owner-outbox-rls.sql`).
