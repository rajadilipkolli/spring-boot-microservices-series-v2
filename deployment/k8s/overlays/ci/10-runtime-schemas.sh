#!/usr/bin/env bash
# Sourced by the PostgreSQL entrypoint when initializing an empty PGDATA.
psql --no-psqlrc --set=ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv runtime_password APP_RUNTIME_PASSWORD
BEGIN;
CREATE ROLE app_runtime LOGIN PASSWORD :'runtime_password'
  NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
CREATE SCHEMA inventory_outbox;
CREATE SCHEMA order_jobs;
GRANT USAGE, CREATE ON SCHEMA inventory_outbox, order_jobs TO app_runtime;
COMMIT;
SQL
