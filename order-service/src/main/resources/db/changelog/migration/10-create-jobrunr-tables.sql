-- liquibase formatted sql
-- preconditions onFail:MARK_RAN onError:HALT
-- precondition-dbms type:postgresql
-- changeset rajakolli:10-create-jobrunr-tables
CREATE TABLE IF NOT EXISTS jobrunr_migrations (
    id NCHAR(36) PRIMARY KEY,
    script VARCHAR(64) NOT NULL,
    installedOn VARCHAR(29) NOT NULL
);

CREATE TABLE IF NOT EXISTS jobrunr_jobs (
    id NCHAR(36) PRIMARY KEY,
    version INT NOT NULL,
    jobAsJson TEXT NOT NULL,
    jobSignature VARCHAR(512) NOT NULL,
    state VARCHAR(36) NOT NULL,
    createdAt TIMESTAMP NOT NULL,
    updatedAt TIMESTAMP NOT NULL,
    scheduledAt TIMESTAMP,
    recurringJobId VARCHAR(128)
);

CREATE TABLE IF NOT EXISTS jobrunr_recurring_jobs (
    id NCHAR(128) PRIMARY KEY,
    version INT NOT NULL,
    jobAsJson TEXT NOT NULL,
    createdAt BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS jobrunr_backgroundjobservers (
    id NCHAR(36) PRIMARY KEY,
    workerPoolSize INT NOT NULL,
    pollIntervalInSeconds INT NOT NULL,
    firstHeartbeat TIMESTAMP(6) NOT NULL,
    lastHeartbeat TIMESTAMP(6) NOT NULL,
    running INT NOT NULL,
    systemTotalMemory BIGINT NOT NULL,
    systemFreeMemory BIGINT NOT NULL,
    systemCpuLoad NUMERIC(3, 2) NOT NULL,
    processMaxMemory BIGINT NOT NULL,
    processFreeMemory BIGINT NOT NULL,
    processAllocatedMemory BIGINT NOT NULL,
    processCpuLoad NUMERIC(3, 2) NOT NULL,
    deletesucceededjobsafter VARCHAR(32),
    permanentlydeletejobsafter VARCHAR(32),
    name VARCHAR(128)
);

CREATE TABLE IF NOT EXISTS jobrunr_metadata (
    id VARCHAR(156) PRIMARY KEY,
    name VARCHAR(92) NOT NULL,
    owner VARCHAR(64) NOT NULL,
    value TEXT NOT NULL,
    createdAt TIMESTAMP(6) NOT NULL,
    updatedAt TIMESTAMP(6) NOT NULL
);

CREATE INDEX IF NOT EXISTS jobrunr_state_idx ON jobrunr_jobs (state);
CREATE INDEX IF NOT EXISTS jobrunr_job_signature_idx ON jobrunr_jobs (jobSignature);
CREATE INDEX IF NOT EXISTS jobrunr_job_created_at_idx ON jobrunr_jobs (createdAt);
CREATE INDEX IF NOT EXISTS jobrunr_job_updated_at_idx ON jobrunr_jobs (updatedAt);
CREATE INDEX IF NOT EXISTS jobrunr_job_scheduled_at_idx ON jobrunr_jobs (scheduledAt);
CREATE INDEX IF NOT EXISTS jobrunr_job_rjid_idx ON jobrunr_jobs (recurringJobId);
CREATE INDEX IF NOT EXISTS jobrunr_bgjobsrvrs_fsthb_idx ON jobrunr_backgroundjobservers (firstHeartbeat);
CREATE INDEX IF NOT EXISTS jobrunr_bgjobsrvrs_lsthb_idx ON jobrunr_backgroundjobservers (lastHeartbeat);

GRANT SELECT, INSERT, UPDATE, DELETE ON
    jobrunr_migrations,
    jobrunr_jobs,
    jobrunr_recurring_jobs,
    jobrunr_backgroundjobservers,
    jobrunr_metadata
TO app_runtime;
