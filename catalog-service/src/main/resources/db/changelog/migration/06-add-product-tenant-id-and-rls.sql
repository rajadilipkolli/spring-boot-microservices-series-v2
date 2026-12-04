-- liquibase formatted sql
-- changeset rajakolli:06-add-product-tenant-id-and-rls
ALTER TABLE products ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64) NOT NULL DEFAULT 'default';
ALTER TABLE products DROP CONSTRAINT IF EXISTS uc_product_code;
ALTER TABLE products DROP CONSTRAINT IF EXISTS uc_tenant_product_code;
ALTER TABLE products ADD CONSTRAINT uc_tenant_product_code UNIQUE (tenant_id, product_code);
CREATE INDEX IF NOT EXISTS idx_products_tenant_id ON products (tenant_id);

ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64) NOT NULL DEFAULT 'default';
CREATE INDEX IF NOT EXISTS idx_outbox_events_tenant_id ON outbox_events (tenant_id);

ALTER TABLE products ENABLE ROW LEVEL SECURITY;
ALTER TABLE products FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_products ON products;
CREATE POLICY tenant_isolation_products ON products
    USING (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    )
    WITH CHECK (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    );

ALTER TABLE outbox_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE outbox_events FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_outbox_events ON outbox_events;
CREATE POLICY tenant_isolation_outbox_events ON outbox_events
    USING (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    )
    WITH CHECK (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    );

-- rollback DROP POLICY IF EXISTS tenant_isolation_outbox_events ON outbox_events;
-- rollback ALTER TABLE outbox_events NO FORCE ROW LEVEL SECURITY;
-- rollback ALTER TABLE outbox_events DISABLE ROW LEVEL SECURITY;
-- rollback DROP INDEX IF EXISTS idx_outbox_events_tenant_id;
-- rollback ALTER TABLE outbox_events DROP COLUMN IF EXISTS tenant_id;
-- rollback DROP POLICY IF EXISTS tenant_isolation_products ON products;
-- rollback ALTER TABLE products NO FORCE ROW LEVEL SECURITY;
-- rollback ALTER TABLE products DISABLE ROW LEVEL SECURITY;
-- rollback DROP INDEX IF EXISTS idx_products_tenant_id;
-- rollback ALTER TABLE products DROP CONSTRAINT IF EXISTS uc_tenant_product_code;
-- rollback ALTER TABLE products ADD CONSTRAINT uc_product_code UNIQUE (product_code);
-- rollback ALTER TABLE products DROP COLUMN IF EXISTS tenant_id;
