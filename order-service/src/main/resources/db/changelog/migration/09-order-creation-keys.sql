--liquibase formatted sql
--changeset rajakolli:09-order-creation-keys
CREATE TABLE order_creation_keys (
    tenant_id VARCHAR(64) NOT NULL,
    key_digest BYTEA NOT NULL,
    response TEXT,
    PRIMARY KEY (tenant_id, key_digest)
);

ALTER TABLE order_creation_keys ENABLE ROW LEVEL SECURITY;
ALTER TABLE order_creation_keys FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_order_creation_keys ON order_creation_keys
    USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
    WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));

GRANT SELECT, INSERT, UPDATE ON order_creation_keys TO app_runtime;

--rollback DROP TABLE order_creation_keys;
