-- liquibase formatted sql
-- changeset rajakolli:07-require-product-tenant
ALTER POLICY tenant_isolation_products ON products
    USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
    WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));

-- rollback ALTER POLICY tenant_isolation_products ON products USING (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true)) WITH CHECK (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true));
