ALTER TABLE auth.user_action_logs
    DROP CONSTRAINT IF EXISTS user_action_logs_action_check;

ALTER TABLE auth.user_action_logs
    ADD CONSTRAINT chk_user_action_logs_action
    CHECK (action IN ('LOCK', 'UNLOCK', 'ROLE_UPDATE', 'ACCOUNT_DELETE'));
