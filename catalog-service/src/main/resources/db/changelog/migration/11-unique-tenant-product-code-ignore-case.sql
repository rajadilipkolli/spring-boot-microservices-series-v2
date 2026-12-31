--liquibase formatted sql

--changeset catalog-service:11-unique-tenant-product-code-ignore-case
CREATE UNIQUE INDEX uq_products_tenant_upper_code ON products (tenant_id, UPPER(product_code));
--rollback DROP INDEX uq_products_tenant_upper_code;
