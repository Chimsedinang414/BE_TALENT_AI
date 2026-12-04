ALTER TABLE jobs.job_posts ADD COLUMN is_hot BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE jobs.job_posts ADD COLUMN hot_started_at TIMESTAMPTZ;
ALTER TABLE jobs.job_posts ADD COLUMN hot_until TIMESTAMPTZ;
ALTER TABLE jobs.job_posts ADD COLUMN hot_grant_id UUID;
ALTER TABLE jobs.job_posts ADD COLUMN hot_subscription_id UUID;
ALTER TABLE jobs.job_posts ADD CONSTRAINT ck_hot_job_grant CHECK(NOT is_hot OR (hot_until IS NOT NULL AND hot_grant_id IS NOT NULL AND hot_subscription_id IS NOT NULL));
CREATE INDEX idx_job_posts_hot_until ON jobs.job_posts(hot_until) WHERE is_hot=true AND is_deleted=false;
CREATE UNIQUE INDEX uq_job_hot_grant ON jobs.job_posts(hot_grant_id) WHERE hot_grant_id IS NOT NULL;
CREATE TABLE jobs.hot_requests (
    request_id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    job_id UUID NOT NULL REFERENCES jobs.job_posts(job_post_id),
    idempotency_key UUID NOT NULL,
    status VARCHAR(20) NOT NULL CHECK(status IN ('PENDING','GRANTED','REJECTED')),
    error_code VARCHAR(100),
    grant_id UUID,
    hot_until TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE(company_id,idempotency_key)
);
CREATE UNIQUE INDEX uq_job_pending_hot_request ON jobs.hot_requests(job_id) WHERE status='PENDING';
CREATE TABLE jobs.revoked_hot_grants (grant_id UUID PRIMARY KEY, revoked_at TIMESTAMPTZ NOT NULL DEFAULT now());
CREATE TABLE jobs.hot_outbox (
    id BIGSERIAL PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    company_id UUID NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    retry_count INT NOT NULL DEFAULT 0,
    last_error TEXT
);
CREATE INDEX idx_hot_outbox_pending ON jobs.hot_outbox(next_attempt_at,id) WHERE published_at IS NULL;
