-- liquibase formatted sql
-- preconditions onFail:MARK_RAN onError:HALT
-- precondition-dbms type:postgresql
-- changeset rajakolli:10-create-outbox-tables
CREATE TABLE IF NOT EXISTS outbox_record (
    id VARCHAR(255) NOT NULL,
    status VARCHAR(20) NOT NULL,
    record_key VARCHAR(255) NOT NULL,
    record_type VARCHAR(255) NOT NULL,
    payload TEXT NOT NULL,
    context TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE,
    failure_count INT NOT NULL,
    failure_reason VARCHAR(1000),
    next_retry_at TIMESTAMP WITH TIME ZONE NOT NULL,
    partition_no INTEGER NOT NULL,
    handler_id VARCHAR(1000) NOT NULL,
    PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_outbox_record_status_next_retry
    ON outbox_record (status, next_retry_at);

GRANT SELECT, INSERT, UPDATE, DELETE ON outbox_record TO app_runtime;
