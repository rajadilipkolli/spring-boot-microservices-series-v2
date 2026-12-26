--liquibase formatted sql

--changeset inventory-service:13-add-inventory-active-code-index
CREATE INDEX IF NOT EXISTS idx_inventory_tenant_code_active
    ON inventory (tenant_id, product_code)
    WHERE deleted = false;
--rollback DROP INDEX IF EXISTS idx_inventory_tenant_code_active;
