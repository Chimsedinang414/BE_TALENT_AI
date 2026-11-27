-- ========================================================
-- Subscription Service - Flyway Migration V3:
-- Bảng lưu các giao dịch kích hoạt gói bị lỗi để DLQ & Saga Compensation
-- ========================================================

CREATE TABLE IF NOT EXISTS subscription.failed_activations (
    id                  UUID PRIMARY KEY,
    order_id            UUID UNIQUE,
    order_code          BIGINT,
    user_id             UUID,
    item_id             VARCHAR(100),
    amount              NUMERIC(15, 2),
    currency            VARCHAR(10),
    payment_provider    VARCHAR(50),
    error_code          VARCHAR(100) NOT NULL,
    error_message       TEXT,
    raw_payload         TEXT NOT NULL,
    status              VARCHAR(40) NOT NULL DEFAULT 'COMPENSATION_REQUESTED',
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_failed_activations_user_id ON subscription.failed_activations (user_id);
CREATE INDEX IF NOT EXISTS idx_failed_activations_status ON subscription.failed_activations (status);
