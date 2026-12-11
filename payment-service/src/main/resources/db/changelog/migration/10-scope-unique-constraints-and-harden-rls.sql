-- liquibase formatted sql
-- changeset rajakolli:10-scope-unique-constraints-and-harden-rls splitStatements:false
-- Scope unique constraints by tenant_id so tenants cannot collide or leak existence
ALTER TABLE payment.customers DROP CONSTRAINT IF EXISTS uc_customers_name_email_key;
ALTER TABLE payment.customers
    ADD CONSTRAINT uc_customers_tenant_name_email_key UNIQUE (tenant_id, name, email);

ALTER TABLE payment.payment_operations DROP CONSTRAINT IF EXISTS uc_payment_operations_operation_key;
ALTER TABLE payment.payment_operations
    ADD CONSTRAINT uc_payment_operations_tenant_operation_key UNIQUE (tenant_id, operation_key);

ALTER TABLE payment.payment_operations DROP CONSTRAINT IF EXISTS uc_payment_operations_downstream_key;
ALTER TABLE payment.payment_operations
    ADD CONSTRAINT uc_payment_operations_tenant_downstream_key UNIQUE (tenant_id, downstream_key);

ALTER TABLE payment.ledger_entries DROP CONSTRAINT IF EXISTS uc_ledger_entries_downstream_key;
ALTER TABLE payment.ledger_entries
    ADD CONSTRAINT uc_ledger_entries_tenant_downstream_key UNIQUE (tenant_id, downstream_key);

ALTER TABLE payment.outbox_events DROP CONSTRAINT IF EXISTS uc_outbox_events_aggregate_event;
ALTER TABLE payment.outbox_events
    ADD CONSTRAINT uc_outbox_events_tenant_aggregate_event UNIQUE (tenant_id, aggregate_id, event_type);

-- Harden RLS policies to fail closed when app.current_tenant is unset or empty
DROP POLICY IF EXISTS tenant_isolation_payment_customers ON payment.customers;
CREATE POLICY tenant_isolation_payment_customers ON payment.customers
    USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
    WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));

DROP POLICY IF EXISTS tenant_isolation_payment_operations ON payment.payment_operations;
DROP POLICY IF EXISTS tenant_isolation_payment_payment_operations ON payment.payment_operations;
CREATE POLICY tenant_isolation_payment_operations ON payment.payment_operations
    USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
    WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));

DROP POLICY IF EXISTS tenant_isolation_payment_ledger_entries ON payment.ledger_entries;
CREATE POLICY tenant_isolation_payment_ledger_entries ON payment.ledger_entries
    USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
    WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));

DROP POLICY IF EXISTS tenant_isolation_payment_outbox_events ON payment.outbox_events;
CREATE POLICY tenant_isolation_payment_outbox_events ON payment.outbox_events
    USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
    WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));

-- Create non-superuser, NOBYPASSRLS runtime role
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'app_runtime') THEN
        CREATE ROLE app_runtime LOGIN PASSWORD '${app_runtime_password}' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
    END IF;
END
$$;

GRANT USAGE ON SCHEMA payment TO app_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA payment TO app_runtime;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA payment TO app_runtime;

-- SECURITY DEFINER helpers for cross-tenant background workers under fail-closed RLS
CREATE OR REPLACE FUNCTION payment.claim_pending_outbox_events(p_limit integer, p_locked_by text)
RETURNS SETOF payment.outbox_events
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, payment
AS $$
DECLARE
    v_now timestamptz := NOW() AT TIME ZONE 'UTC';
    v_claimed_ids bigint[];
BEGIN
    IF p_limit <= 0 THEN
        RETURN;
    END IF;
    SELECT ARRAY(
        SELECT id
        FROM payment.outbox_events
        WHERE status = 'PENDING'
        ORDER BY created_at ASC
        LIMIT p_limit
        FOR UPDATE SKIP LOCKED
    ) INTO v_claimed_ids;

    IF v_claimed_ids IS NULL OR array_length(v_claimed_ids, 1) IS NULL THEN
        RETURN;
    END IF;

    RETURN QUERY
    UPDATE payment.outbox_events
    SET status = 'PROCESSING',
        locked_at = v_now,
        locked_by = p_locked_by,
        version = version + 1,
        updated_at = v_now
    WHERE id = ANY(v_claimed_ids)
    RETURNING *;
END;
$$;

CREATE OR REPLACE FUNCTION payment.reap_stale_outbox_events(p_threshold timestamptz, p_max_retries integer)
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, payment
AS $$
DECLARE
    v_now timestamptz := NOW() AT TIME ZONE 'UTC';
    v_updated integer;
BEGIN
    UPDATE payment.outbox_events
    SET status = CASE
            WHEN retry_count + 1 >= p_max_retries THEN 'FAILED'
            ELSE 'PENDING'
        END,
        error_message = CASE
            WHEN retry_count + 1 >= p_max_retries
                THEN 'Exceeded max retries while reaping orphaned event'
            ELSE error_message
        END,
        retry_count = retry_count + 1,
        version = version + 1,
        locked_at = NULL,
        locked_by = NULL,
        updated_at = v_now
    WHERE status = 'PROCESSING' AND locked_at < p_threshold;
    GET DIAGNOSTICS v_updated = ROW_COUNT;
    RETURN v_updated;
END;
$$;

CREATE OR REPLACE FUNCTION payment.claim_reconciliation_batch(
    p_owner_id text,
    p_lease_until timestamptz,
    p_limit integer
)
RETURNS SETOF payment.payment_operations
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, payment
AS $$
DECLARE
    v_now timestamptz := NOW() AT TIME ZONE 'UTC';
    v_claimed_ids bigint[];
BEGIN
    IF p_limit <= 0 THEN
        RETURN;
    END IF;
    SELECT ARRAY(
        SELECT id
        FROM payment.payment_operations
        WHERE status = 'RECEIVED'
           OR (status = 'IN_FLIGHT' AND lease_until < v_now)
           OR (status = 'UNKNOWN' AND (next_reconcile_at IS NULL OR next_reconcile_at <= v_now))
        ORDER BY created_at ASC
        LIMIT p_limit
        FOR UPDATE SKIP LOCKED
    ) INTO v_claimed_ids;

    IF v_claimed_ids IS NULL OR array_length(v_claimed_ids, 1) IS NULL THEN
        RETURN;
    END IF;

    RETURN QUERY
    UPDATE payment.payment_operations
    SET status = 'IN_FLIGHT',
        owner_id = p_owner_id,
        lease_until = p_lease_until,
        fencing_token = fencing_token + 1,
        attempt_count = attempt_count + 1,
        updated_at = v_now
    WHERE id = ANY(v_claimed_ids)
    RETURNING *;
END;
$$;

REVOKE ALL ON FUNCTION payment.claim_pending_outbox_events(integer, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION payment.reap_stale_outbox_events(timestamptz, integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION payment.claim_reconciliation_batch(text, timestamptz, integer) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION payment.claim_pending_outbox_events(integer, text) TO app_runtime;
GRANT EXECUTE ON FUNCTION payment.reap_stale_outbox_events(timestamptz, integer) TO app_runtime;
GRANT EXECUTE ON FUNCTION payment.claim_reconciliation_batch(text, timestamptz, integer) TO app_runtime;

-- rollback REVOKE EXECUTE ON FUNCTION payment.claim_reconciliation_batch(text, timestamptz, integer) FROM app_runtime;
-- rollback REVOKE EXECUTE ON FUNCTION payment.reap_stale_outbox_events(timestamptz, integer) FROM app_runtime;
-- rollback REVOKE EXECUTE ON FUNCTION payment.claim_pending_outbox_events(integer, text) FROM app_runtime;
-- rollback DROP FUNCTION IF EXISTS payment.claim_reconciliation_batch(text, timestamptz, integer);
-- rollback DROP FUNCTION IF EXISTS payment.reap_stale_outbox_events(timestamptz, integer);
-- rollback DROP FUNCTION IF EXISTS payment.claim_pending_outbox_events(integer, text);
-- rollback DROP POLICY IF EXISTS tenant_isolation_payment_outbox_events ON payment.outbox_events;
-- rollback CREATE POLICY tenant_isolation_payment_outbox_events ON payment.outbox_events USING (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true)) WITH CHECK (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true));
-- rollback DROP POLICY IF EXISTS tenant_isolation_payment_ledger_entries ON payment.ledger_entries;
-- rollback CREATE POLICY tenant_isolation_payment_ledger_entries ON payment.ledger_entries USING (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true)) WITH CHECK (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true));
-- rollback DROP POLICY IF EXISTS tenant_isolation_payment_operations ON payment.payment_operations;
-- rollback CREATE POLICY tenant_isolation_payment_operations ON payment.payment_operations USING (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true)) WITH CHECK (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true));
-- rollback DROP POLICY IF EXISTS tenant_isolation_payment_customers ON payment.customers;
-- rollback CREATE POLICY tenant_isolation_payment_customers ON payment.customers USING (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true)) WITH CHECK (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true));
-- rollback ALTER TABLE payment.outbox_events DROP CONSTRAINT IF EXISTS uc_outbox_events_tenant_aggregate_event;
-- rollback ALTER TABLE payment.outbox_events ADD CONSTRAINT uc_outbox_events_aggregate_event UNIQUE (aggregate_id, event_type);
-- rollback ALTER TABLE payment.ledger_entries DROP CONSTRAINT IF EXISTS uc_ledger_entries_tenant_downstream_key;
-- rollback ALTER TABLE payment.ledger_entries ADD CONSTRAINT uc_ledger_entries_downstream_key UNIQUE (downstream_key);
-- rollback ALTER TABLE payment.payment_operations DROP CONSTRAINT IF EXISTS uc_payment_operations_tenant_downstream_key;
-- rollback ALTER TABLE payment.payment_operations ADD CONSTRAINT uc_payment_operations_downstream_key UNIQUE (downstream_key);
-- rollback ALTER TABLE payment.payment_operations DROP CONSTRAINT IF EXISTS uc_payment_operations_tenant_operation_key;
-- rollback ALTER TABLE payment.payment_operations ADD CONSTRAINT uc_payment_operations_operation_key UNIQUE (operation_key);
-- rollback ALTER TABLE payment.customers DROP CONSTRAINT IF EXISTS uc_customers_tenant_name_email_key;
-- rollback ALTER TABLE payment.customers ADD CONSTRAINT uc_customers_name_email_key UNIQUE (name, email);
