--liquibase formatted sql

--changeset inventory-service:14-add-inventory-availability-revision
ALTER TABLE inventory
    ADD COLUMN IF NOT EXISTS availability_revision BIGINT NOT NULL DEFAULT 0;

--rollback ALTER TABLE inventory DROP COLUMN IF EXISTS availability_revision;
