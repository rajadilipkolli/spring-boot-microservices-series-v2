-- liquibase formatted sql
-- changeset rajakolli:12-create-processed-messages dbms:postgresql

-- Persistent storage for the common JDBC idempotency store.
CREATE TABLE IF NOT EXISTS processed_messages (
    message_key VARCHAR(255) PRIMARY KEY,
    status VARCHAR(32) NOT NULL,
    result TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_processed_messages_expires_at ON processed_messages (expires_at);

GRANT SELECT, INSERT, UPDATE, DELETE ON processed_messages TO app_runtime;
