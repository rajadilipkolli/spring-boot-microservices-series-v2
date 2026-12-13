-- liquibase formatted sql
-- changeset rajakolli:08-harden-rls-and-runtime-role splitStatements:false
-- Harden outbox_events RLS to fail closed when app.current_tenant is unset/empty
DROP POLICY IF EXISTS tenant_isolation_outbox_events ON outbox_events;
CREATE POLICY tenant_isolation_outbox_events ON outbox_events
    USING (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''))
    WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant', true), ''));

-- Create non-superuser, NOBYPASSRLS runtime role for application pools
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'app_runtime') THEN
        CREATE ROLE app_runtime LOGIN PASSWORD '${app_runtime_password}' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
    END IF;
END
$$;

GRANT USAGE ON SCHEMA public TO app_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO app_runtime;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO app_runtime;

-- SECURITY DEFINER helpers for cross-tenant outbox polling and housekeeping under fail-closed RLS
CREATE OR REPLACE FUNCTION claim_catalog_outbox_events(p_limit integer)
RETURNS SETOF outbox_events
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
BEGIN
    IF p_limit <= 0 THEN
        RETURN;
    END IF;
    RETURN QUERY
    UPDATE outbox_events
    SET status = 'PROCESSING', locked_at = NOW(), version = version + 1
    WHERE id IN (
        SELECT id FROM outbox_events
        WHERE status = 'PENDING'
        ORDER BY created_at ASC
        LIMIT p_limit
        FOR UPDATE SKIP LOCKED
    )
    RETURNING *;
END;
$$;

CREATE OR REPLACE FUNCTION reap_catalog_outbox_events(p_threshold timestamptz, p_max_retries integer)
RETURNS bigint
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_updated bigint;
BEGIN
    UPDATE outbox_events
    SET status = CASE
            WHEN retry_count + 1 >= p_max_retries THEN 'FAILED'
            ELSE 'PENDING'
        END,
        processed_at = CASE
            WHEN retry_count + 1 >= p_max_retries THEN CURRENT_TIMESTAMP
            ELSE processed_at
        END,
        locked_at = NULL,
        retry_count = retry_count + 1,
        version = version + 1,
        error_message = CASE
            WHEN retry_count + 1 >= p_max_retries
                THEN 'Exceeded max retries while reaping orphaned event'
            ELSE error_message
        END
    WHERE status = 'PROCESSING' AND locked_at < p_threshold;
    GET DIAGNOSTICS v_updated = ROW_COUNT;
    RETURN v_updated;
END;
$$;

CREATE OR REPLACE FUNCTION count_catalog_outbox_events_by_status(p_status text)
RETURNS bigint
LANGUAGE sql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
    SELECT COUNT(*) FROM outbox_events WHERE status = p_status;
$$;

CREATE OR REPLACE FUNCTION delete_catalog_outbox_events_created_before(p_status text, p_cutoff timestamptz)
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_deleted integer;
BEGIN
    DELETE FROM outbox_events WHERE status = p_status AND created_at < p_cutoff;
    GET DIAGNOSTICS v_deleted = ROW_COUNT;
    RETURN v_deleted;
END;
$$;

CREATE OR REPLACE FUNCTION delete_catalog_outbox_events_processed_before(p_status text, p_cutoff timestamptz)
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_deleted integer;
BEGIN
    DELETE FROM outbox_events
    WHERE status = p_status AND processed_at IS NOT NULL AND processed_at < p_cutoff;
    GET DIAGNOSTICS v_deleted = ROW_COUNT;
    RETURN v_deleted;
END;
$$;

REVOKE ALL ON FUNCTION claim_catalog_outbox_events(integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION reap_catalog_outbox_events(timestamptz, integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION count_catalog_outbox_events_by_status(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION delete_catalog_outbox_events_created_before(text, timestamptz) FROM PUBLIC;
REVOKE ALL ON FUNCTION delete_catalog_outbox_events_processed_before(text, timestamptz) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION claim_catalog_outbox_events(integer) TO app_runtime;
GRANT EXECUTE ON FUNCTION reap_catalog_outbox_events(timestamptz, integer) TO app_runtime;
GRANT EXECUTE ON FUNCTION count_catalog_outbox_events_by_status(text) TO app_runtime;
GRANT EXECUTE ON FUNCTION delete_catalog_outbox_events_created_before(text, timestamptz) TO app_runtime;
GRANT EXECUTE ON FUNCTION delete_catalog_outbox_events_processed_before(text, timestamptz) TO app_runtime;

-- rollback REVOKE EXECUTE ON FUNCTION delete_catalog_outbox_events_processed_before(text, timestamptz) FROM app_runtime;
-- rollback REVOKE EXECUTE ON FUNCTION delete_catalog_outbox_events_created_before(text, timestamptz) FROM app_runtime;
-- rollback REVOKE EXECUTE ON FUNCTION count_catalog_outbox_events_by_status(text) FROM app_runtime;
-- rollback REVOKE EXECUTE ON FUNCTION reap_catalog_outbox_events(timestamptz, integer) FROM app_runtime;
-- rollback REVOKE EXECUTE ON FUNCTION claim_catalog_outbox_events(integer) FROM app_runtime;
-- rollback DROP FUNCTION IF EXISTS delete_catalog_outbox_events_processed_before(text, timestamptz);
-- rollback DROP FUNCTION IF EXISTS delete_catalog_outbox_events_created_before(text, timestamptz);
-- rollback DROP FUNCTION IF EXISTS count_catalog_outbox_events_by_status(text);
-- rollback DROP FUNCTION IF EXISTS reap_catalog_outbox_events(timestamptz, integer);
-- rollback DROP FUNCTION IF EXISTS claim_catalog_outbox_events(integer);
-- rollback DROP POLICY IF EXISTS tenant_isolation_outbox_events ON outbox_events;
-- rollback CREATE POLICY tenant_isolation_outbox_events ON outbox_events USING (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true)) WITH CHECK (NULLIF(current_setting('app.current_tenant', true), '') IS NULL OR tenant_id = current_setting('app.current_tenant', true));
