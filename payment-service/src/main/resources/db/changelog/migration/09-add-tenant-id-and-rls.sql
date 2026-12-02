-- liquibase formatted sql
-- changeset rajakolli:09-add-tenant-id-and-rls
ALTER TABLE payment.customers ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64) NOT NULL DEFAULT 'default';
CREATE INDEX IF NOT EXISTS idx_payment_customers_tenant_id ON payment.customers (tenant_id);

ALTER TABLE payment.payment_operations ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64) NOT NULL DEFAULT 'default';
CREATE INDEX IF NOT EXISTS idx_payment_operations_tenant_id ON payment.payment_operations (tenant_id);

ALTER TABLE payment.ledger_entries ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64) NOT NULL DEFAULT 'default';
CREATE INDEX IF NOT EXISTS idx_payment_ledger_entries_tenant_id ON payment.ledger_entries (tenant_id);

ALTER TABLE payment.outbox_events ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64) NOT NULL DEFAULT 'default';
CREATE INDEX IF NOT EXISTS idx_payment_outbox_events_tenant_id ON payment.outbox_events (tenant_id);

ALTER TABLE payment.customers ENABLE ROW LEVEL SECURITY;
ALTER TABLE payment.customers FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_payment_customers ON payment.customers;
CREATE POLICY tenant_isolation_payment_customers ON payment.customers
    USING (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    )
    WITH CHECK (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    );

ALTER TABLE payment.payment_operations ENABLE ROW LEVEL SECURITY;
ALTER TABLE payment.payment_operations FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_payment_operations ON payment.payment_operations;
CREATE POLICY tenant_isolation_payment_operations ON payment.payment_operations
    USING (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    )
    WITH CHECK (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    );

ALTER TABLE payment.ledger_entries ENABLE ROW LEVEL SECURITY;
ALTER TABLE payment.ledger_entries FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_payment_ledger_entries ON payment.ledger_entries;
CREATE POLICY tenant_isolation_payment_ledger_entries ON payment.ledger_entries
    USING (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    )
    WITH CHECK (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    );

ALTER TABLE payment.outbox_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE payment.outbox_events FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_payment_outbox_events ON payment.outbox_events;
CREATE POLICY tenant_isolation_payment_outbox_events ON payment.outbox_events
    USING (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    )
    WITH CHECK (
        NULLIF(current_setting('app.current_tenant', true), '') IS NULL
        OR tenant_id = current_setting('app.current_tenant', true)
    );

-- rollback DROP POLICY IF EXISTS tenant_isolation_payment_outbox_events ON payment.outbox_events;
-- rollback ALTER TABLE payment.outbox_events NO FORCE ROW LEVEL SECURITY;
-- rollback ALTER TABLE payment.outbox_events DISABLE ROW LEVEL SECURITY;
-- rollback DROP INDEX IF EXISTS payment.idx_payment_outbox_events_tenant_id;
-- rollback ALTER TABLE payment.outbox_events DROP COLUMN IF EXISTS tenant_id;
-- rollback DROP POLICY IF EXISTS tenant_isolation_payment_ledger_entries ON payment.ledger_entries;
-- rollback ALTER TABLE payment.ledger_entries NO FORCE ROW LEVEL SECURITY;
-- rollback ALTER TABLE payment.ledger_entries DISABLE ROW LEVEL SECURITY;
-- rollback DROP INDEX IF EXISTS payment.idx_payment_ledger_entries_tenant_id;
-- rollback ALTER TABLE payment.ledger_entries DROP COLUMN IF EXISTS tenant_id;
-- rollback DROP POLICY IF EXISTS tenant_isolation_payment_operations ON payment.payment_operations;
-- rollback ALTER TABLE payment.payment_operations NO FORCE ROW LEVEL SECURITY;
-- rollback ALTER TABLE payment.payment_operations DISABLE ROW LEVEL SECURITY;
-- rollback DROP INDEX IF EXISTS payment.idx_payment_operations_tenant_id;
-- rollback ALTER TABLE payment.payment_operations DROP COLUMN IF EXISTS tenant_id;
-- rollback DROP POLICY IF EXISTS tenant_isolation_payment_customers ON payment.customers;
-- rollback ALTER TABLE payment.customers NO FORCE ROW LEVEL SECURITY;
-- rollback ALTER TABLE payment.customers DISABLE ROW LEVEL SECURITY;
-- rollback DROP INDEX IF EXISTS payment.idx_payment_customers_tenant_id;
-- rollback ALTER TABLE payment.customers DROP COLUMN IF EXISTS tenant_id;
