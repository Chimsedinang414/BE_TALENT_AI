ALTER TABLE jobs.job_moderation_logs
    ADD COLUMN report_id UUID,
    ADD COLUMN job_snapshot TEXT;

CREATE UNIQUE INDEX uq_job_moderation_report ON jobs.job_moderation_logs (report_id);

ALTER TABLE jobs.job_moderation_logs ADD CONSTRAINT ck_report_moderation_evidence
    CHECK (report_id IS NULL OR (job_snapshot IS NOT NULL AND action IN ('HIDE', 'SOFT_DELETE')));
