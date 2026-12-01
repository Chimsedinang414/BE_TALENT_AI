ALTER TABLE jobs.company_visibility
    ADD COLUMN IF NOT EXISTS company_status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE';

CREATE TABLE IF NOT EXISTS jobs.user_visibility (
    user_id UUID PRIMARY KEY,
    locked BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_user_visibility_locked
    ON jobs.user_visibility (user_id)
    WHERE locked = TRUE;
