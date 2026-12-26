-- liquibase formatted sql
-- changeset rajakolli:11-complete-outbox-schema dbms:postgresql

-- Namastack JDBC 1.10.1 uses these tables to register instances and assign partitions.
CREATE TABLE IF NOT EXISTS outbox_instance (
    instance_id VARCHAR(255) PRIMARY KEY,
    hostname VARCHAR(255) NOT NULL,
    port INTEGER NOT NULL,
    status VARCHAR(50) NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_heartbeat TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS outbox_partition (
    partition_number INTEGER PRIMARY KEY,
    instance_id VARCHAR(255),
    version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_outbox_instance_status_heartbeat
    ON outbox_instance (status, last_heartbeat);
CREATE INDEX IF NOT EXISTS idx_outbox_instance_last_heartbeat
    ON outbox_instance (last_heartbeat);
CREATE INDEX IF NOT EXISTS idx_outbox_instance_status
    ON outbox_instance (status);
CREATE INDEX IF NOT EXISTS idx_outbox_partition_instance_id
    ON outbox_partition (instance_id);

-- Migration 10 already supplies the index on (status, next_retry_at).
CREATE INDEX IF NOT EXISTS idx_outbox_record_record_key_created
    ON outbox_record (record_key, created_at);
CREATE INDEX IF NOT EXISTS idx_outbox_record_partition_status_retry
    ON outbox_record (partition_no, status, next_retry_at);
CREATE INDEX IF NOT EXISTS idx_outbox_record_status
    ON outbox_record (status);
CREATE INDEX IF NOT EXISTS idx_outbox_record_record_key_completed_created
    ON outbox_record (record_key, completed_at, created_at);

GRANT SELECT, INSERT, UPDATE, DELETE ON outbox_instance, outbox_partition TO app_runtime;
