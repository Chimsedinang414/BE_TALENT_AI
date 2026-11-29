-- ========================================================
-- Subscription Service - Flyway Migration V4:
-- 1. Bảng processed_events đảm bảo idempotency bền vững trong cùng transaction DB
-- 2. Cột bonus_limit trên usage_counters hỗ trợ cộng dồn hạn mức còn dư khi gia hạn cùng gói
-- 3. Bổ sung cột dead_lettered_at, last_error & index dọn dẹp cho bảng subscription.outbox
-- ========================================================

CREATE TABLE IF NOT EXISTS subscription.processed_events (
    event_key       VARCHAR(150) PRIMARY KEY,
    event_type      VARCHAR(100) NOT NULL,
    order_id        UUID,
    subscription_id UUID,
    processed_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_processed_events_order_id
    ON subscription.processed_events (order_id);

-- Backfill lịch sử order_id đã kích hoạt trước đây để chống replay trùng
INSERT INTO subscription.processed_events (event_key, event_type, order_id, subscription_id, processed_at)
SELECT 'payment.completed:order:' || order_id::text,
       'payment.completed',
       order_id,
       id,
       COALESCE(updated_at, created_at, NOW())
FROM subscription.subscriptions
WHERE order_id IS NOT NULL
ON CONFLICT (event_key) DO NOTHING;

ALTER TABLE subscription.usage_counters
    ADD COLUMN IF NOT EXISTS bonus_limit INT NOT NULL DEFAULT 0;

ALTER TABLE subscription.outbox
    ADD COLUMN IF NOT EXISTS dead_lettered_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS last_error TEXT;

DROP INDEX IF EXISTS subscription.idx_subscription_outbox_unpublished;
CREATE INDEX IF NOT EXISTS idx_subscription_outbox_unpublished
    ON subscription.outbox (created_at)
    WHERE published_at IS NULL AND dead_lettered_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_subscription_outbox_published_at
    ON subscription.outbox (published_at)
    WHERE published_at IS NOT NULL;
