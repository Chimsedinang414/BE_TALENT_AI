CREATE TABLE subscription.usage_consumptions (
    reference_id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    period_id UUID NOT NULL REFERENCES subscription.periods(id),
    feature_key VARCHAR(100) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    used INT NOT NULL CHECK (used >= 0),
    quota_limit INT NOT NULL CHECK (quota_limit >= 0),
    unlimited BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_usage_consumptions_company_period
    ON subscription.usage_consumptions(company_id, period_id, feature_key);
