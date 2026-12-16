--liquibase formatted sql

--changeset raja:08-processed_messages_ddl
CREATE TABLE IF NOT EXISTS processed_messages
(
    message_key VARCHAR(255) PRIMARY KEY,
    status      VARCHAR(32)  NOT NULL,
    result      TEXT,
    created_at  TIMESTAMPTZ  NOT NULL,
    expires_at  TIMESTAMPTZ  NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_processed_messages_expires_at ON processed_messages (expires_at);
--rollback DROP TABLE IF EXISTS processed_messages;
