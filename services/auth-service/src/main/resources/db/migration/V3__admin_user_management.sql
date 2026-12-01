CREATE EXTENSION IF NOT EXISTS pg_trgm;

ALTER TABLE auth.users
    ADD COLUMN IF NOT EXISTS locked_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS locked_reason VARCHAR(500),
    ADD COLUMN IF NOT EXISTS locked_by UUID,
    ADD COLUMN IF NOT EXISTS tokens_valid_after TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE auth.users
    DROP CONSTRAINT IF EXISTS chk_users_lock_consistency;

ALTER TABLE auth.users
    ADD CONSTRAINT chk_users_lock_consistency
    CHECK (status = 'DISABLED' OR locked_at IS NULL);

CREATE INDEX IF NOT EXISTS idx_users_status_created_at
    ON auth.users (status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_users_email_trgm
    ON auth.users USING gin (lower(email) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_users_display_name_trgm
    ON auth.users USING gin (lower(display_name) gin_trgm_ops);

CREATE TABLE IF NOT EXISTS auth.user_action_logs (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES auth.users (id),
    actor_id UUID NOT NULL REFERENCES auth.users (id),
    actor_email VARCHAR(255) NOT NULL,
    actor_display_name VARCHAR(100) NOT NULL,
    action VARCHAR(50) NOT NULL CHECK (action IN ('LOCK', 'UNLOCK', 'ROLE_UPDATE')),
    reason VARCHAR(500) NOT NULL,
    old_value JSONB,
    new_value JSONB,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_user_action_logs_user_created
    ON auth.user_action_logs (user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_user_action_logs_actor
    ON auth.user_action_logs (actor_id);
