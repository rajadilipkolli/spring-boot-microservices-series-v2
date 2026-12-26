# Entity-Relationship Diagram: Order Service

```mermaid
erDiagram
    ORDERS ||--o{ ORDER_ITEMS : "contains"

    ORDERS {
        bigint id PK "TSID"
        varchar(64) tenant_id "RLS"
        bigint customer_id
        text status
        text source
        text delivery_address_line1
        text delivery_address_line2
        text delivery_address_city
        text delivery_address_state
        text delivery_address_zip_code
        text delivery_address_country
        smallint version
        boolean deleted
        text created_by
        timestamptz created_date
        text last_modified_by
        timestamptz last_modified_date
    }

    ORDER_ITEMS {
        bigint id PK "TSID"
        varchar(64) tenant_id "RLS"
        bigint order_id FK
        text product_code "UK with order_id"
        int quantity
        numeric product_price
    }

    ORDER_CREATION_KEYS {
        varchar(64) tenant_id PK "RLS"
        bytea key_digest PK "sha256"
        text response
    }

    PROCESSED_MESSAGES {
        varchar(255) message_key PK
        varchar(32) status
        text result
        timestamptz created_at
        timestamptz expires_at
    }

    EVENT_PUBLICATION {
        uuid id PK
        text listener_id
        text event_type
        text serialized_event
        timestamptz publication_date
        timestamptz completion_date
        text status
        int completion_attempts
        timestamptz last_resubmission_date
    }

    JOBRUNR_JOBS {
        nchar(36) id PK
        int version
        text jobAsJson
        varchar(512) jobSignature
        varchar(36) state
        timestamp createdAt
        timestamp updatedAt
        timestamp scheduledAt
        varchar(128) recurringJobId
    }
```
