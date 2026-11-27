\getenv matching_db_password MATCHING_DB_PASSWORD

-- Safe to run on a new PostgreSQL volume or an existing local volume.
SELECT format('CREATE ROLE svc_matching LOGIN PASSWORD %L', :'matching_db_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'svc_matching') \gexec
ALTER ROLE svc_matching PASSWORD :'matching_db_password';

SELECT 'CREATE DATABASE searchjob_matching'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'searchjob_matching') \gexec
REVOKE CONNECT ON DATABASE searchjob_matching FROM PUBLIC;
GRANT CONNECT ON DATABASE searchjob_matching TO svc_matching;

\connect searchjob_matching

CREATE SCHEMA IF NOT EXISTS matching;
CREATE TABLE IF NOT EXISTS matching.processed_events (
    event_id UUID PRIMARY KEY,
    event_type TEXT NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
GRANT USAGE ON SCHEMA matching TO svc_matching;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA matching TO svc_matching;
ALTER DEFAULT PRIVILEGES IN SCHEMA matching
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO svc_matching;

CREATE TABLE IF NOT EXISTS matching.match_results (
    id UUID PRIMARY KEY,
    type TEXT NOT NULL CHECK (type IN ('PREVIEW', 'APPLICATION')),
    status TEXT NOT NULL CHECK (status IN ('PENDING', 'SCORED', 'FAILED')),
    candidate_id UUID,
    cv_id UUID NOT NULL,
    job_id UUID NOT NULL,
    application_id UUID,
    job_version INTEGER NOT NULL CHECK (job_version >= 0),
    cv_hash TEXT NOT NULL CHECK (BTRIM(cv_hash) <> ''),
    model_version TEXT NOT NULL CHECK (BTRIM(model_version) <> ''),
    score NUMERIC(5,2) CHECK (score BETWEEN 0 AND 100),
    details JSONB,
    error_code TEXT,
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    scored_at TIMESTAMPTZ,
    CHECK (
        (type = 'PREVIEW' AND candidate_id IS NOT NULL AND application_id IS NULL)
        OR (type = 'APPLICATION' AND application_id IS NOT NULL)
    ),
    CHECK (
        (status = 'PENDING' AND score IS NULL AND details IS NULL AND error_code IS NULL AND scored_at IS NULL)
        OR (status = 'SCORED' AND score IS NOT NULL AND details IS NOT NULL AND error_code IS NULL AND scored_at IS NOT NULL)
        OR (status = 'FAILED' AND score IS NULL AND details IS NULL AND error_code IS NOT NULL AND BTRIM(error_code) <> '' AND scored_at IS NULL)
    ),
    CHECK (details IS NULL OR jsonb_typeof(details) = 'object'),
    CHECK (details IS NULL OR score = (details->>'score')::NUMERIC)
);

-- Older volumes used > 0, while published jobs may have initial version 0.
ALTER TABLE matching.match_results DROP CONSTRAINT IF EXISTS match_results_job_version_check;
ALTER TABLE matching.match_results ADD CONSTRAINT match_results_job_version_check CHECK (job_version >= 0);

-- A failed result remains for audit; a new attempt may create a new row.
CREATE UNIQUE INDEX IF NOT EXISTS ux_match_application_current
    ON matching.match_results (application_id, job_version, cv_hash, model_version)
    WHERE type = 'APPLICATION' AND status <> 'FAILED';
CREATE UNIQUE INDEX IF NOT EXISTS ux_match_preview_current
    ON matching.match_results (candidate_id, cv_id, job_id, job_version, cv_hash, model_version)
    WHERE type = 'PREVIEW' AND status <> 'FAILED';
CREATE INDEX IF NOT EXISTS ix_match_preview_lookup
    ON matching.match_results (candidate_id, job_id, cv_id, created_at DESC)
    WHERE type = 'PREVIEW';
CREATE INDEX IF NOT EXISTS ix_match_application_lookup
    ON matching.match_results (application_id, created_at DESC)
    WHERE type = 'APPLICATION';
CREATE INDEX IF NOT EXISTS ix_match_pending
    ON matching.match_results (created_at, id) WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS ix_match_ranking
    ON matching.match_results (job_id, score DESC, id)
    WHERE type = 'APPLICATION' AND status = 'SCORED';

CREATE TABLE IF NOT EXISTS matching.ranking_tasks (
    id UUID PRIMARY KEY,
    job_id UUID NOT NULL,
    model_version TEXT NOT NULL CHECK (BTRIM(model_version) <> ''),
    status TEXT NOT NULL CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'PARTIAL', 'FAILED')),
    total_items INTEGER NOT NULL DEFAULT 0 CHECK (total_items >= 0),
    requested_by UUID NOT NULL,
    error_code TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_ranking_task_active_job
    ON matching.ranking_tasks (job_id) WHERE status IN ('PENDING', 'RUNNING');
CREATE INDEX IF NOT EXISTS ix_ranking_task_latest
    ON matching.ranking_tasks (job_id, created_at DESC, id);

CREATE TABLE IF NOT EXISTS matching.ranking_task_items (
    task_id UUID NOT NULL REFERENCES matching.ranking_tasks(id) ON DELETE CASCADE,
    application_id UUID NOT NULL,
    match_result_id UUID REFERENCES matching.match_results(id),
    rank INTEGER CHECK (rank > 0),
    PRIMARY KEY (task_id, application_id)
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_ranking_item_rank
    ON matching.ranking_task_items (task_id, rank) WHERE rank IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_ranking_item_result
    ON matching.ranking_task_items (match_result_id);

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA matching TO svc_matching;
