ALTER TABLE jobs.job_posts ADD COLUMN closed_at TIMESTAMPTZ;
ALTER TABLE jobs.job_posts ADD COLUMN close_reason VARCHAR(500);
CREATE TABLE jobs.company_visibility (
    company_id UUID PRIMARY KEY,
    eligible BOOLEAN NOT NULL,
    checked_at TIMESTAMPTZ NOT NULL,
    valid_until TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_company_visibility_window CHECK (valid_until >= checked_at)
);
CREATE INDEX idx_job_posts_expiration ON jobs.job_posts(deadline, job_post_id)
    WHERE is_deleted = FALSE AND post_status IN ('ACTIVE', 'PAUSED');
CREATE INDEX idx_company_visibility_refresh ON jobs.company_visibility(checked_at);
