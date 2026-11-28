-- ============================================================================
-- Payment Service - Flyway Migration V4:
-- 1. Composite unique constraint (provider, provider_txn_id) on transactions
-- 2. Outbox DLQ columns (dead_lettered_at, last_error) + partial indexes
-- 3. Idempotency key expiration index for cleanup jobs
-- ============================================================================

ALTER TABLE payment.transactions
    DROP CONSTRAINT IF EXISTS transactions_provider_txn_id_key;

DO $$
DECLARE
    constraint_name_var TEXT;
BEGIN
    SELECT c.conname
    INTO constraint_name_var
    FROM pg_constraint c
             JOIN pg_class t ON c.conrelid = t.oid
             JOIN pg_namespace n ON t.relnamespace = n.oid
             JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY (c.conkey)
    WHERE n.nspname = 'payment'
      AND t.relname = 'transactions'
      AND c.contype = 'u'
      AND array_length(c.conkey, 1) = 1
      AND a.attname = 'provider_txn_id'
    LIMIT 1;

    IF constraint_name_var IS NOT NULL THEN
        EXECUTE format('ALTER TABLE payment.transactions DROP CONSTRAINT %I', constraint_name_var);
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
                 JOIN pg_class t ON c.conrelid = t.oid
                 JOIN pg_namespace n ON t.relnamespace = n.oid
        WHERE n.nspname = 'payment'
          AND t.relname = 'transactions'
          AND c.conname = 'uq_transactions_provider_txn'
    ) THEN
        ALTER TABLE payment.transactions
            ADD CONSTRAINT uq_transactions_provider_txn UNIQUE (provider, provider_txn_id);
    END IF;
END $$;

ALTER TABLE payment.outbox
    ADD COLUMN IF NOT EXISTS dead_lettered_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS last_error TEXT;

DROP INDEX IF EXISTS payment.idx_outbox_unpublished;

CREATE INDEX IF NOT EXISTS idx_outbox_unpublished
    ON payment.outbox (created_at)
    WHERE published_at IS NULL AND dead_lettered_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_outbox_published_at
    ON payment.outbox (published_at)
    WHERE published_at IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_idempotency_keys_expires_at
    ON payment.idempotency_keys (expires_at);
