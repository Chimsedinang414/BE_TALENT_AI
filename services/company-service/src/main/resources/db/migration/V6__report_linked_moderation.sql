-- Apply on the company database as its owner during deployment, like the other
-- company migrations (this service currently uses Hibernate update, not Flyway).
CREATE TABLE IF NOT EXISTS company.user_reports (
    id UUID PRIMARY KEY,
    reporter_user_id UUID NOT NULL,
    target_type VARCHAR(30) NOT NULL,
    target_id VARCHAR(255) NOT NULL,
    target_title VARCHAR(255),
    reason VARCHAR(50) NOT NULL,
    description TEXT NOT NULL,
    evidence_url VARCHAR(2048),
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    admin_note TEXT,
    resolved_by UUID,
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE company.user_reports
    ADD COLUMN IF NOT EXISTS job_snapshot TEXT,
    ADD COLUMN IF NOT EXISTS moderated_job_snapshot TEXT,
    ADD COLUMN IF NOT EXISTS moderation_action VARCHAR(30),
    ADD COLUMN IF NOT EXISTS action_reason VARCHAR(500),
    ADD COLUMN IF NOT EXISTS action_by UUID,
    ADD COLUMN IF NOT EXISTS moderation_log_id UUID,
    ADD COLUMN IF NOT EXISTS action_at TIMESTAMPTZ;

-- Hibernate update does not widen an existing enum CHECK when adding HATE_SPEECH.
DO $$
DECLARE existing_check RECORD;
BEGIN
    FOR existing_check IN
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'company.user_reports'::regclass AND contype = 'c'
          AND (SELECT attnum FROM pg_attribute
               WHERE attrelid = 'company.user_reports'::regclass AND attname = 'reason') = ANY (conkey)
    LOOP
        EXECUTE format('ALTER TABLE company.user_reports DROP CONSTRAINT %I', existing_check.conname);
    END LOOP;
END $$;

ALTER TABLE company.user_reports ADD CONSTRAINT ck_user_reports_reason
    CHECK (reason IN ('FRAUD', 'SPAM', 'FAKE_INFO', 'SALARY_SCAM', 'INAPPROPRIATE_CONTENT', 'HATE_SPEECH', 'OTHER'));

CREATE INDEX IF NOT EXISTS idx_user_reports_moderation_log ON company.user_reports (moderation_log_id);
