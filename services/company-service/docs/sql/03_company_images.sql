-- Apply to existing databases. New databases use 01_company_schema.sql.
ALTER TABLE company.companies
    ADD COLUMN IF NOT EXISTS logo_public_id VARCHAR(512),
    ADD COLUMN IF NOT EXISTS cover_image_public_id VARCHAR(512);
