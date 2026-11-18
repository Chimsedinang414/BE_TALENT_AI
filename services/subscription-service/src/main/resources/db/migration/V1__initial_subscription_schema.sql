-- ========================================================
-- Subscription Service - Flyway Migration V1: Initial Schema
-- ========================================================

-- 1. Bảng Gói Dịch Vụ (Plans)
CREATE TABLE IF NOT EXISTS subscription.plans (
    id                  UUID PRIMARY KEY,
    code                VARCHAR(50) NOT NULL UNIQUE,
    name                VARCHAR(150) NOT NULL,
    description         TEXT,
    price               NUMERIC(15, 2) NOT NULL DEFAULT 0,
    currency            VARCHAR(10) NOT NULL DEFAULT 'VND',
    duration_days       INT NOT NULL DEFAULT 30,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_plans_code ON subscription.plans (code);
CREATE INDEX IF NOT EXISTS idx_plans_is_active ON subscription.plans (is_active);

-- 2. Bảng Quyền Lợi Gói (Plan Features)
CREATE TABLE IF NOT EXISTS subscription.plan_features (
    id                  BIGSERIAL PRIMARY KEY,
    plan_id             UUID NOT NULL REFERENCES subscription.plans (id) ON DELETE CASCADE,
    feature_key         VARCHAR(100) NOT NULL,
    limit_value         VARCHAR(100) NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_plan_feature UNIQUE (plan_id, feature_key)
);

CREATE INDEX IF NOT EXISTS idx_plan_features_plan_id ON subscription.plan_features (plan_id);

-- 3. Bảng Thuê Bao Người Dùng (Subscriptions)
CREATE TABLE IF NOT EXISTS subscription.subscriptions (
    id                  UUID PRIMARY KEY,
    user_id             UUID NOT NULL,
    plan_id             UUID NOT NULL REFERENCES subscription.plans (id),
    order_id            UUID,
    status              VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    started_at          TIMESTAMPTZ NOT NULL,
    expires_at          TIMESTAMPTZ NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_subscriptions_user_status ON subscription.subscriptions (user_id, status);
CREATE INDEX IF NOT EXISTS idx_subscriptions_expires_at ON subscription.subscriptions (expires_at);
CREATE INDEX IF NOT EXISTS idx_subscriptions_order_id ON subscription.subscriptions (order_id);

-- 4. Bảng Bộ Đếm Sử Dụng Hạn Mức (Usage Counters)
CREATE TABLE IF NOT EXISTS subscription.usage_counters (
    id                  BIGSERIAL PRIMARY KEY,
    subscription_id     UUID NOT NULL REFERENCES subscription.subscriptions (id) ON DELETE CASCADE,
    feature_key         VARCHAR(100) NOT NULL,
    used_count          INT NOT NULL DEFAULT 0,
    period_start        TIMESTAMPTZ NOT NULL,
    period_end          TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_sub_feature_period UNIQUE (subscription_id, feature_key, period_start)
);

CREATE INDEX IF NOT EXISTS idx_usage_counters_sub_feature ON subscription.usage_counters (subscription_id, feature_key);

-- 5. Seed dữ liệu các gói mặc định (Initial Subscription Plans)
INSERT INTO subscription.plans (id, code, name, description, price, currency, duration_days, is_active)
VALUES
    ('11111111-0000-0000-0000-000000000001', 'FREE', 'Gói Khởi Động (Free)', 'Gói miễn phí cơ bản dành cho nhà tuyển dụng mới trải nghiệm', 0, 'VND', 30, true),
    ('4a7f01c8-8924-42b7-a38f-9a489d81d290', 'BASIC', 'Gói Tiêu Chuẩn (Basic)', 'Gói chuyên nghiệp đăng tối đa 10 tin tuyển dụng và tìm 50 hồ sơ ứng viên', 499000, 'VND', 30, true),
    ('7b8c9d0e-1f2a-3b4c-5d6e-7f8a9b0c1d2e', 'PRO', 'Gói Nâng Cao (Pro)', 'Gói cao cấp không giới hạn tính năng kèm AI Matching ưu tiên', 1499000, 'VND', 30, true)
ON CONFLICT (code) DO NOTHING;

-- Seed quyền lợi cho gói FREE
INSERT INTO subscription.plan_features (plan_id, feature_key, limit_value)
VALUES
    ('11111111-0000-0000-0000-000000000001', 'MAX_POSTS', '2'),
    ('11111111-0000-0000-0000-000000000001', 'JOB_DISPLAY_DAYS', '15'),
    ('11111111-0000-0000-0000-000000000001', 'CV_SEARCH_LIMIT', '0'),
    ('11111111-0000-0000-0000-000000000001', 'AI_MATCHING', 'false')
ON CONFLICT ON CONSTRAINT uq_plan_feature DO NOTHING;

-- Seed quyền lợi cho gói BASIC
INSERT INTO subscription.plan_features (plan_id, feature_key, limit_value)
VALUES
    ('4a7f01c8-8924-42b7-a38f-9a489d81d290', 'MAX_POSTS', '10'),
    ('4a7f01c8-8924-42b7-a38f-9a489d81d290', 'JOB_DISPLAY_DAYS', '30'),
    ('4a7f01c8-8924-42b7-a38f-9a489d81d290', 'CV_SEARCH_LIMIT', '50'),
    ('4a7f01c8-8924-42b7-a38f-9a489d81d290', 'AI_MATCHING', 'true')
ON CONFLICT ON CONSTRAINT uq_plan_feature DO NOTHING;

-- Seed quyền lợi cho gói PRO
INSERT INTO subscription.plan_features (plan_id, feature_key, limit_value)
VALUES
    ('7b8c9d0e-1f2a-3b4c-5d6e-7f8a9b0c1d2e', 'MAX_POSTS', '50'),
    ('7b8c9d0e-1f2a-3b4c-5d6e-7f8a9b0c1d2e', 'JOB_DISPLAY_DAYS', '60'),
    ('7b8c9d0e-1f2a-3b4c-5d6e-7f8a9b0c1d2e', 'CV_SEARCH_LIMIT', '200'),
    ('7b8c9d0e-1f2a-3b4c-5d6e-7f8a9b0c1d2e', 'AI_MATCHING', 'true')
ON CONFLICT ON CONSTRAINT uq_plan_feature DO NOTHING;

