-- liquibase formatted sql
-- changeset rajakolli:12-add-tenant-product-counts-and-cursor-index splitStatements:false
-- Partial index supporting keyset/cursor pagination ordered by ascending ID under tenant RLS.
CREATE INDEX IF NOT EXISTS idx_products_tenant_id_active
    ON products (tenant_id, id)
    WHERE deleted = false;

-- rollback DROP INDEX IF EXISTS idx_products_tenant_id_active;
