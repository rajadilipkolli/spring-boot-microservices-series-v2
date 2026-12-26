--liquibase formatted sql

--changeset catalog-service:10-add-upper-product-code-index
CREATE INDEX IF NOT EXISTS idx_products_tenant_upper_code_active
    ON products (tenant_id, UPPER(product_code))
    WHERE deleted = false;
--rollback DROP INDEX IF EXISTS idx_products_tenant_upper_code_active;
