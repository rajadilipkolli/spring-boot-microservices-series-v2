--liquibase formatted sql

--changeset raja:12-create_dlt_records_table
CREATE TABLE IF NOT EXISTS dlt_records
(
    id                 BIGSERIAL PRIMARY KEY,
    original_topic     VARCHAR(255) NOT NULL,
    dlt_topic          VARCHAR(255) NOT NULL,
    original_partition INTEGER      NOT NULL DEFAULT -1,
    original_offset    BIGINT       NOT NULL DEFAULT -1,
    message_key        VARCHAR(255),
    payload            TEXT,
    tenant_id          TEXT,
    exception_class    VARCHAR(512),
    exception_message  TEXT,
    status             VARCHAR(32)  NOT NULL DEFAULT 'PENDING',
    retry_count        INTEGER      NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_dlt_records_status ON dlt_records (status);
CREATE INDEX IF NOT EXISTS idx_dlt_records_original_topic ON dlt_records (original_topic);
--rollback DROP TABLE IF EXISTS dlt_records;
