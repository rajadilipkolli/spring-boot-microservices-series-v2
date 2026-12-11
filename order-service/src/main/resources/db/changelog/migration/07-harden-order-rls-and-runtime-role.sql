-- liquibase formatted sql
-- preconditions onFail:MARK_RAN onError:HALT
-- precondition-dbms type:postgresql
-- changeset rajakolli:07-harden-order-rls-and-runtime-role splitStatements:false
DROP POLICY IF EXISTS tenant_isolation_orders ON orders;
CREATE POLICY tenant_isolation_orders ON orders
    USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
    WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));

DROP POLICY IF EXISTS tenant_isolation_order_items ON order_items;
CREATE POLICY tenant_isolation_order_items ON order_items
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

CREATE OR REPLACE FUNCTION find_retryable_new_orders(p_cutoff timestamptz)
RETURNS TABLE(id bigint, tenant_id varchar)
LANGUAGE sql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
    SELECT o.id, o.tenant_id
    FROM orders o
    WHERE o.status = 'NEW'
      AND o.last_modified_date < p_cutoff
    ORDER BY o.id ASC;
$$;

REVOKE ALL ON FUNCTION find_retryable_new_orders(timestamptz) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION find_retryable_new_orders(timestamptz) TO app_runtime;

-- rollback REVOKE EXECUTE ON FUNCTION find_retryable_new_orders(timestamptz) FROM app_runtime;
-- rollback DROP FUNCTION IF EXISTS find_retryable_new_orders(timestamptz);
-- rollback DROP POLICY IF EXISTS tenant_isolation_order_items ON order_items;
-- rollback CREATE POLICY tenant_isolation_order_items ON order_items USING (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true)) WITH CHECK (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true));
-- rollback DROP POLICY IF EXISTS tenant_isolation_orders ON orders;
-- rollback CREATE POLICY tenant_isolation_orders ON orders USING (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true)) WITH CHECK (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true));
