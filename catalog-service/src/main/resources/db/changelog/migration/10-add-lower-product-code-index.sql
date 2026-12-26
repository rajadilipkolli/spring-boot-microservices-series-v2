--liquibase formatted sql

--changeset catalog-service:10-add-lower-product-code-index
CREATE INDEX IF NOT EXISTS idx_products_tenant_lower_code_active
    ON products (tenant_id, LOWER(product_code))
    WHERE deleted = false;
--rollback DROP INDEX IF EXISTS idx_products_tenant_lower_code_active;
