-- liquibase formatted sql
-- changeset rajakolli:06-add-order-tenant-id-and-rls
ALTER TABLE orders ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64) NOT NULL DEFAULT 'default';
CREATE INDEX IF NOT EXISTS idx_orders_tenant_id ON orders (tenant_id);

ALTER TABLE order_items ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64) NOT NULL DEFAULT 'default';
CREATE INDEX IF NOT EXISTS idx_order_items_tenant_id ON order_items (tenant_id);

ALTER TABLE orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE orders FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_orders ON orders;
CREATE POLICY tenant_isolation_orders ON orders
    USING (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    )
    WITH CHECK (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    );

ALTER TABLE order_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE order_items FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_order_items ON order_items;
CREATE POLICY tenant_isolation_order_items ON order_items
    USING (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    )
    WITH CHECK (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    );

-- rollback DROP POLICY IF EXISTS tenant_isolation_order_items ON order_items;
-- rollback ALTER TABLE order_items NO FORCE ROW LEVEL SECURITY;
-- rollback ALTER TABLE order_items DISABLE ROW LEVEL SECURITY;
-- rollback DROP INDEX IF EXISTS idx_order_items_tenant_id;
-- rollback ALTER TABLE order_items DROP COLUMN IF EXISTS tenant_id;
-- rollback DROP POLICY IF EXISTS tenant_isolation_orders ON orders;
-- rollback ALTER TABLE orders NO FORCE ROW LEVEL SECURITY;
-- rollback ALTER TABLE orders DISABLE ROW LEVEL SECURITY;
-- rollback DROP INDEX IF EXISTS idx_orders_tenant_id;
-- rollback ALTER TABLE orders DROP COLUMN IF EXISTS tenant_id;
