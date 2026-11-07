ALTER TABLE jobs.job_posts
    ADD COLUMN salary_min_vnd BIGINT CHECK (salary_min_vnd >= 0),
    ADD COLUMN salary_max_vnd BIGINT CHECK (salary_max_vnd >= 0),
    ADD CONSTRAINT chk_salary_vnd_range CHECK (salary_min_vnd <= salary_max_vnd);

-- Use the same configured rate as new/updated posts. Other currencies remain unconverted.
UPDATE jobs.job_posts
SET salary_min_vnd = CASE salary_currency
        WHEN 'VND' THEN salary_min
        WHEN 'USD' THEN ROUND(salary_min::NUMERIC * ${salaryUsdToVndRate})::BIGINT END,
    salary_max_vnd = CASE salary_currency
        WHEN 'VND' THEN salary_max
        WHEN 'USD' THEN ROUND(salary_max::NUMERIC * ${salaryUsdToVndRate})::BIGINT END;

CREATE INDEX idx_job_posts_salary_min_vnd ON jobs.job_posts (salary_min_vnd);
CREATE INDEX idx_job_posts_salary_max_vnd ON jobs.job_posts (salary_max_vnd);
