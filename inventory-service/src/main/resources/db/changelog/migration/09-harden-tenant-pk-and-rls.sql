-- liquibase formatted sql
-- changeset rajakolli:09-harden-tenant-pk-and-rls splitStatements:false
ALTER TABLE processed_order_events DROP CONSTRAINT IF EXISTS processed_order_events_pkey;
ALTER TABLE processed_order_events ADD PRIMARY KEY (tenant_id, order_id, event_type);

DROP POLICY IF EXISTS tenant_isolation_inventory ON inventory;
CREATE POLICY tenant_isolation_inventory ON inventory
    USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
    WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));

DROP POLICY IF EXISTS tenant_isolation_processed_order_events ON processed_order_events;
CREATE POLICY tenant_isolation_processed_order_events ON processed_order_events
    USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
    WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'app_runtime') THEN
        CREATE ROLE app_runtime LOGIN PASSWORD '${app_runtime_password}' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
    END IF;
END
$$;

GRANT USAGE ON SCHEMA public TO app_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO app_runtime;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO app_runtime;

-- rollback DROP POLICY IF EXISTS tenant_isolation_processed_order_events ON processed_order_events;
-- rollback CREATE POLICY tenant_isolation_processed_order_events ON processed_order_events USING (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true)) WITH CHECK (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true));
-- rollback DROP POLICY IF EXISTS tenant_isolation_inventory ON inventory;
-- rollback CREATE POLICY tenant_isolation_inventory ON inventory USING (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true)) WITH CHECK (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true));
-- rollback ALTER TABLE processed_order_events DROP CONSTRAINT IF EXISTS processed_order_events_pkey;
-- rollback ALTER TABLE processed_order_events ADD PRIMARY KEY (order_id, event_type);
