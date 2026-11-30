ALTER TABLE jobs.job_posts
    ADD COLUMN IF NOT EXISTS reviewed_by UUID,
    ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS moderation_note VARCHAR(500),
    ADD COLUMN IF NOT EXISTS hidden_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS hidden_by UUID,
    ADD COLUMN IF NOT EXISTS hidden_reason VARCHAR(500),
    ADD COLUMN IF NOT EXISTS deleted_by UUID,
    ADD COLUMN IF NOT EXISTS delete_reason VARCHAR(500);

CREATE INDEX IF NOT EXISTS idx_job_posts_admin_status_created
    ON jobs.job_posts (post_status, is_deleted, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_job_posts_admin_company
    ON jobs.job_posts (company_id, post_status, created_at DESC);

CREATE TABLE IF NOT EXISTS jobs.job_moderation_logs (
    id UUID PRIMARY KEY,
    job_post_id UUID NOT NULL REFERENCES jobs.job_posts (job_post_id),
    actor_id UUID NOT NULL,
    action VARCHAR(50) NOT NULL CHECK (action IN ('APPROVE', 'REJECT', 'HIDE', 'UNHIDE', 'SOFT_DELETE')),
    reason VARCHAR(500) NOT NULL,
    old_status VARCHAR(30) NOT NULL,
    new_status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_job_moderation_logs_job_created
    ON jobs.job_moderation_logs (job_post_id, created_at DESC);
