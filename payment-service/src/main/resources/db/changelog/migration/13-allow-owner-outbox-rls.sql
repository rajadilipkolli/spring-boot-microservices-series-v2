-- liquibase formatted sql
-- changeset rajakolli:13-allow-owner-outbox-rls
-- Keep RLS enabled for app_runtime while allowing table owner SECURITY DEFINER outbox functions
-- to claim and reap cross-tenant rows without granting BYPASSRLS to any role.
ALTER TABLE payment.outbox_events NO FORCE ROW LEVEL SECURITY;

-- rollback ALTER TABLE payment.outbox_events FORCE ROW LEVEL SECURITY;
