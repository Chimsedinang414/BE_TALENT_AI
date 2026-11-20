ALTER TABLE company.company_assets
    ADD COLUMN IF NOT EXISTS cloudinary_url VARCHAR(2048),
    ADD COLUMN IF NOT EXISTS cloudinary_public_id VARCHAR(512);
