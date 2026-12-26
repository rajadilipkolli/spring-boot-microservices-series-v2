--liquibase formatted sql

--changeset payment-service:14-add-customers-tenant-lookup-indexes
CREATE INDEX IF NOT EXISTS idx_customers_tenant_email
    ON payment.customers (tenant_id, email);
CREATE INDEX IF NOT EXISTS idx_customers_tenant_name
    ON payment.customers (tenant_id, name);
--rollback DROP INDEX IF EXISTS payment.idx_customers_tenant_name;
--rollback DROP INDEX IF EXISTS payment.idx_customers_tenant_email;
