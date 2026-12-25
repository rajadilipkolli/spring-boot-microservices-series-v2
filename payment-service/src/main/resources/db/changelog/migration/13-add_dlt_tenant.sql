--liquibase formatted sql

--changeset raja:13-add_dlt_tenant
ALTER TABLE dlt_records ADD COLUMN tenant_id TEXT;
--rollback ALTER TABLE dlt_records DROP COLUMN tenant_id;
