ALTER TABLE jobs.job_categories
    ADD COLUMN industry_id BIGINT CHECK (industry_id > 0),
    ADD COLUMN is_active BOOLEAN NOT NULL DEFAULT TRUE;

CREATE INDEX idx_job_categories_industry ON jobs.job_categories(industry_id);
-- Fail migration on ambiguous existing names rather than silently merging referenced categories.
CREATE UNIQUE INDEX uk_job_categories_normalized_name
    ON jobs.job_categories(lower(btrim(category_name)));

-- Durable tombstones also prevent delayed/concurrent writes from restoring a deleted parent.
CREATE TABLE jobs.deleted_industries (
    industry_id BIGINT PRIMARY KEY CHECK (industry_id > 0)
);
