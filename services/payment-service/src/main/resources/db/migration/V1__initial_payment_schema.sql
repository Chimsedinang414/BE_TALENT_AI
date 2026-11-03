-- ========================================================
-- Payment Service - Flyway Migration V1: Initial Schema
-- ========================================================

-- 1. Bảng Đơn Hàng (Orders)
CREATE TABLE IF NOT EXISTS payment.orders (
    id                  UUID PRIMARY KEY,
    order_code          BIGINT NOT NULL UNIQUE,
    user_id             UUID NOT NULL,
    item_type           VARCHAR(50) NOT NULL,
    item_id             VARCHAR(100) NOT NULL,
    amount              NUMERIC(15, 2) NOT NULL CHECK (amount >= 0),
    currency            VARCHAR(10) NOT NULL DEFAULT 'VND',
    description         VARCHAR(255) NOT NULL,
    status              VARCHAR(30) NOT NULL DEFAULT 'CREATED',
    payment_url         TEXT,
    qr_code_url         TEXT,
    expires_at          TIMESTAMPTZ NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_orders_user_id ON payment.orders (user_id);
CREATE INDEX IF NOT EXISTS idx_orders_status ON payment.orders (status);
CREATE INDEX IF NOT EXISTS idx_orders_order_code ON payment.orders (order_code);

-- 2. Bảng Giao Dịch (Transactions)
CREATE TABLE IF NOT EXISTS payment.transactions (
    id                  UUID PRIMARY KEY,
    order_id            UUID NOT NULL REFERENCES payment.orders (id) ON DELETE RESTRICT,
    provider            VARCHAR(50) NOT NULL,
    provider_txn_id     VARCHAR(150) UNIQUE,
    provider_order_id   VARCHAR(150),
    amount              NUMERIC(15, 2) NOT NULL,
    currency            VARCHAR(10) NOT NULL DEFAULT 'VND',
    status              VARCHAR(30) NOT NULL,
    raw_response        TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_transactions_order_id ON payment.transactions (order_id);
CREATE INDEX IF NOT EXISTS idx_transactions_provider_txn ON payment.transactions (provider, provider_txn_id);

-- 3. Bảng Nhật Ký Webhook (Webhook Audit Logs)
CREATE TABLE IF NOT EXISTS payment.webhook_logs (
    id                  BIGSERIAL PRIMARY KEY,
    provider            VARCHAR(50) NOT NULL,
    headers             TEXT,
    payload             TEXT NOT NULL,
    signature_valid     BOOLEAN NOT NULL,
    ip_address          VARCHAR(50),
    received_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 4. Bảng Idempotency Keys (Bảo vệ API tạo Order & Webhook)
CREATE TABLE IF NOT EXISTS payment.idempotency_keys (
    key                 VARCHAR(255) PRIMARY KEY,
    request_hash        VARCHAR(64) NOT NULL,
    response_status     INT NOT NULL,
    response_body       TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at          TIMESTAMPTZ NOT NULL
);

-- 5. Bảng Transactional Outbox (Đảm bảo đồng bộ Event-driven)
CREATE TABLE IF NOT EXISTS payment.outbox (
    id                  BIGSERIAL PRIMARY KEY,
    aggregate_type      VARCHAR(100) NOT NULL,
    aggregate_id        VARCHAR(100) NOT NULL,
    event_type          VARCHAR(100) NOT NULL,
    payload             TEXT NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    published_at        TIMESTAMPTZ,
    retry_count         INT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_outbox_unpublished ON payment.outbox (created_at)
    WHERE published_at IS NULL;

