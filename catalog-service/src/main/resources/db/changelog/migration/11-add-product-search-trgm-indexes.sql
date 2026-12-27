--liquibase formatted sql

--changeset catalog-service:11-add-product-search-trgm-indexes
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE INDEX IF NOT EXISTS idx_products_name_trgm
    ON products USING gin (product_name gin_trgm_ops)
    WHERE deleted = false;
CREATE INDEX IF NOT EXISTS idx_products_description_trgm
    ON products USING gin (description gin_trgm_ops)
    WHERE deleted = false;
--rollback DROP INDEX IF EXISTS idx_products_description_trgm;
--rollback DROP INDEX IF EXISTS idx_products_name_trgm;
