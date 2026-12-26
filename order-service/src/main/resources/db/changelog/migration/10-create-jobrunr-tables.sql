-- liquibase formatted sql
-- preconditions onFail:MARK_RAN onError:HALT
-- precondition-dbms type:postgresql
-- changeset rajakolli:10-create-jobrunr-tables
-- PostgreSQL schema for JobRunr 9.1.1 (through v017). Update via Liquibase when upgrading JobRunr.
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
CREATE INDEX IF NOT EXISTS jobrunr_jobs_state_updated_idx ON jobrunr_jobs (state, updatedAt);
CREATE INDEX IF NOT EXISTS jobrunr_job_scheduled_at_idx ON jobrunr_jobs (scheduledAt);
CREATE INDEX IF NOT EXISTS jobrunr_job_rci_idx ON jobrunr_jobs (recurringJobId);
CREATE INDEX IF NOT EXISTS jobrunr_bgjobsrvrs_fsthb_idx ON jobrunr_backgroundjobservers (firstHeartbeat);
CREATE INDEX IF NOT EXISTS jobrunr_bgjobsrvrs_lsthb_idx ON jobrunr_backgroundjobservers (lastHeartbeat);

CREATE INDEX IF NOT EXISTS jobrunr_recurring_job_created_at_idx ON jobrunr_recurring_jobs (createdAt);

INSERT INTO jobrunr_metadata (id, name, owner, value, createdAt, updatedAt)
VALUES ('succeeded-jobs-counter-cluster', 'succeeded-jobs-counter', 'cluster', '0',
        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (id) DO NOTHING;

CREATE OR REPLACE VIEW jobrunr_jobs_stats AS
SELECT count(*)::numeric AS total,
       (count(*) FILTER (WHERE state = 'AWAITING'))::numeric AS awaiting,
       (count(*) FILTER (WHERE state = 'SCHEDULED'))::numeric AS scheduled,
       (count(*) FILTER (WHERE state = 'ENQUEUED'))::numeric AS enqueued,
       (count(*) FILTER (WHERE state = 'PROCESSING'))::numeric AS processing,
       (count(*) FILTER (WHERE state = 'PROCESSED'))::numeric AS processed,
       (count(*) FILTER (WHERE state = 'FAILED'))::numeric AS failed,
       (count(*) FILTER (WHERE state = 'SUCCEEDED'))::numeric AS succeeded,
       COALESCE((SELECT CAST(CAST(value AS CHAR(10)) AS NUMERIC(10, 0))
                 FROM jobrunr_metadata WHERE id = 'succeeded-jobs-counter-cluster'), 0) AS allTimeSucceeded,
       (count(*) FILTER (WHERE state = 'DELETED'))::numeric AS deleted,
       (SELECT count(*) FROM jobrunr_backgroundjobservers) AS nbrOfBackgroundJobServers,
       (SELECT count(*) FROM jobrunr_recurring_jobs) AS nbrOfRecurringJobs
FROM jobrunr_jobs;

GRANT SELECT ON jobrunr_jobs_stats TO app_runtime;

GRANT SELECT, INSERT, UPDATE, DELETE ON
    jobrunr_migrations,
    jobrunr_jobs,
    jobrunr_recurring_jobs,
    jobrunr_backgroundjobservers,
    jobrunr_metadata
TO app_runtime;
