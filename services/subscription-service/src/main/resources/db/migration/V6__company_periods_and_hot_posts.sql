ALTER TABLE subscription.subscriptions ADD COLUMN company_id UUID;
CREATE UNIQUE INDEX uq_subscription_active_per_company ON subscription.subscriptions(company_id)
    WHERE status='ACTIVE' AND company_id IS NOT NULL;

-- Ownership is resolved via company-service, never by a cross-database join.
CREATE TABLE subscription.company_accounts (
    company_id UUID PRIMARY KEY,
    user_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE subscription.periods (
    id UUID PRIMARY KEY,
    subscription_id UUID NOT NULL REFERENCES subscription.subscriptions(id),
    company_id UUID NOT NULL,
    order_id UUID UNIQUE,
    plan_snapshot JSONB NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    hot_limit INT NOT NULL CHECK(hot_limit>=0),
    hot_used INT NOT NULL DEFAULT 0 CHECK(hot_used>=0 AND hot_used<=hot_limit),
    status VARCHAR(20) NOT NULL CHECK(status IN ('VALID','REVOKED')),
    CHECK(ends_at>starts_at)
);
CREATE INDEX idx_periods_current ON subscription.periods(subscription_id, starts_at, ends_at) WHERE status='VALID';
CREATE TABLE subscription.refunded_orders (order_id UUID PRIMARY KEY, refunded_at TIMESTAMPTZ NOT NULL DEFAULT now());
CREATE TABLE subscription.order_locks (order_id UUID PRIMARY KEY);
CREATE TABLE subscription.period_feature_usage (
    period_id UUID NOT NULL REFERENCES subscription.periods(id),
    feature_key VARCHAR(100) NOT NULL,
    used INT NOT NULL DEFAULT 0 CHECK(used>=0),
    PRIMARY KEY(period_id,feature_key)
);
CREATE TABLE subscription.hot_grants (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    period_id UUID NOT NULL REFERENCES subscription.periods(id),
    subscription_id UUID NOT NULL REFERENCES subscription.subscriptions(id),
    job_id UUID NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL CHECK(status IN ('GRANTED','RELEASED','REVOKED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_hot_grant_job_period ON subscription.hot_grants(period_id,job_id) WHERE status='GRANTED';
CREATE TABLE subscription.hot_requests (
    request_id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    job_id UUID NOT NULL,
    grant_id UUID REFERENCES subscription.hot_grants(id),
    error_code VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 10/50 are hot-post allowances, no longer ordinary-post limits for paid plans.
INSERT INTO subscription.plan_features(plan_id,feature_key,limit_value)
SELECT id,'HOT_POSTS',CASE code WHEN 'BASIC' THEN '10' WHEN 'PRO' THEN '50' ELSE '0' END
FROM subscription.plans WHERE code IN ('FREE','BASIC','PRO')
ON CONFLICT ON CONSTRAINT uq_plan_feature DO UPDATE SET limit_value=EXCLUDED.limit_value;
UPDATE subscription.plan_features SET limit_value='UNLIMITED'
WHERE feature_key='MAX_POSTS' AND plan_id IN (SELECT id FROM subscription.plans WHERE code IN ('BASIC','PRO'));
UPDATE subscription.plans SET description='10 hot job postings per 30-day period' WHERE code='BASIC';
UPDATE subscription.plans SET description='50 hot job postings per 30-day period' WHERE code='PRO';
