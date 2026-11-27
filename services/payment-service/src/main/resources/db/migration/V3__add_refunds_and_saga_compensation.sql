-- ========================================================
-- Payment Service - Flyway Migration V3:
-- Bảng refunds phục vụ API hoàn tiền & Saga Compensation
-- ========================================================

CREATE TABLE IF NOT EXISTS payment.refunds (
    id                  UUID PRIMARY KEY,
    order_id            UUID NOT NULL REFERENCES payment.orders (id) ON DELETE RESTRICT,
    transaction_id      UUID REFERENCES payment.transactions (id) ON DELETE RESTRICT,
    user_id             UUID NOT NULL,
    initiated_by        UUID,
    amount              NUMERIC(15, 2) NOT NULL CHECK (amount > 0),
    currency            VARCHAR(10) NOT NULL DEFAULT 'VND',
    provider            VARCHAR(50) NOT NULL,
    provider_refund_id  VARCHAR(150),
    reason              VARCHAR(500) NOT NULL,
    source              VARCHAR(50) NOT NULL,
    status              VARCHAR(30) NOT NULL,
    raw_response        TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_refunds_order_id ON payment.refunds (order_id);
CREATE INDEX IF NOT EXISTS idx_refunds_user_id ON payment.refunds (user_id);
CREATE INDEX IF NOT EXISTS idx_refunds_status ON payment.refunds (status);
