-- liquibase formatted sql
-- changeset rajakolli:08-add-tenant-id-and-rls
ALTER TABLE inventory ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64) NOT NULL DEFAULT 'default';
ALTER TABLE inventory DROP CONSTRAINT IF EXISTS inventory_product_code_key;
ALTER TABLE inventory ADD CONSTRAINT inventory_tenant_product_code_key UNIQUE (tenant_id, product_code);
CREATE INDEX IF NOT EXISTS idx_inventory_tenant_id ON inventory (tenant_id);

ALTER TABLE processed_order_events ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64) NOT NULL DEFAULT 'default';
CREATE INDEX IF NOT EXISTS idx_processed_order_events_tenant_id ON processed_order_events (tenant_id);

ALTER TABLE inventory ENABLE ROW LEVEL SECURITY;
ALTER TABLE inventory FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_inventory ON inventory;
CREATE POLICY tenant_isolation_inventory ON inventory
    USING (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    )
    WITH CHECK (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    );

ALTER TABLE processed_order_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE processed_order_events FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_processed_order_events ON processed_order_events;
CREATE POLICY tenant_isolation_processed_order_events ON processed_order_events
    USING (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    )
    WITH CHECK (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    );

-- rollback DROP POLICY IF EXISTS tenant_isolation_processed_order_events ON processed_order_events;
-- rollback ALTER TABLE processed_order_events NO FORCE ROW LEVEL SECURITY;
-- rollback ALTER TABLE processed_order_events DISABLE ROW LEVEL SECURITY;
-- rollback DROP INDEX IF EXISTS idx_processed_order_events_tenant_id;
-- rollback ALTER TABLE processed_order_events DROP COLUMN IF EXISTS tenant_id;
-- rollback DROP POLICY IF EXISTS tenant_isolation_inventory ON inventory;
-- rollback ALTER TABLE inventory NO FORCE ROW LEVEL SECURITY;
-- rollback ALTER TABLE inventory DISABLE ROW LEVEL SECURITY;
-- rollback DROP INDEX IF EXISTS idx_inventory_tenant_id;
-- rollback ALTER TABLE inventory DROP CONSTRAINT IF EXISTS inventory_tenant_product_code_key;
-- rollback ALTER TABLE inventory ADD CONSTRAINT inventory_product_code_key UNIQUE (product_code);
-- rollback ALTER TABLE inventory DROP COLUMN IF EXISTS tenant_id;
