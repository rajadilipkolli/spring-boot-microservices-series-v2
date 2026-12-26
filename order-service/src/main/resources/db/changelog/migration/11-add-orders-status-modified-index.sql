--liquibase formatted sql

--changeset order-service:11-add-orders-status-modified-index
CREATE INDEX IF NOT EXISTS idx_orders_status_modified_id
    ON orders (status, last_modified_date, id)
    WHERE deleted = false;
--rollback DROP INDEX IF EXISTS idx_orders_status_modified_id;
