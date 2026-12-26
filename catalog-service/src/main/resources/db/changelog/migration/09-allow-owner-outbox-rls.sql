-- liquibase formatted sql
-- changeset rajakolli:09-allow-owner-outbox-rls
-- Keep RLS enabled for app_runtime while allowing table owner SECURITY DEFINER outbox functions
-- to claim and reap cross-tenant rows without granting BYPASSRLS to any role.
ALTER TABLE outbox_events NO FORCE ROW LEVEL SECURITY;

-- rollback ALTER TABLE outbox_events FORCE ROW LEVEL SECURITY;
