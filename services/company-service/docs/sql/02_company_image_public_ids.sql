-- Run as the table owner in database searchjob_company.
-- Existing companies and image URLs are preserved. Safe to run again.
BEGIN;

ALTER TABLE company.companies
    ADD COLUMN IF NOT EXISTS logo_public_id VARCHAR(512),
    ADD COLUMN IF NOT EXISTS cover_image_public_id VARCHAR(512);

COMMIT;
