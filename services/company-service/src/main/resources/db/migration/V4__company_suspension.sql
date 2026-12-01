ALTER TABLE company.companies
    ADD COLUMN IF NOT EXISTS status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN IF NOT EXISTS suspended_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS suspended_reason VARCHAR(500),
    ADD COLUMN IF NOT EXISTS suspended_by UUID;

ALTER TABLE company.companies
    DROP CONSTRAINT IF EXISTS chk_companies_status;

ALTER TABLE company.companies
    ADD CONSTRAINT chk_companies_status
    CHECK (status IN ('ACTIVE', 'SUSPENDED'));

CREATE INDEX IF NOT EXISTS idx_companies_status
    ON company.companies (status);
