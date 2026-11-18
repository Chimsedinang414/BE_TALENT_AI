CREATE SCHEMA IF NOT EXISTS company;

CREATE TABLE IF NOT EXISTS company.company_assets (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id             UUID,
    company_name           VARCHAR(255) NOT NULL,
    asset_kind             VARCHAR(50) NOT NULL,
    source_format          VARCHAR(20) NOT NULL,
    mime_type              VARCHAR(100) NOT NULL,
    original_filename      VARCHAR(512) NOT NULL,
    original_file_path     VARCHAR(2048),
    normalized_file_path   VARCHAR(2048),
    source_url             VARCHAR(2048),
    license                VARCHAR(100),
    sha256                 CHAR(64) NOT NULL,
    file_size_bytes        BIGINT NOT NULL,
    original_width         INTEGER,
    original_height        INTEGER,
    normalized_width       INTEGER,
    normalized_height      INTEGER,
    is_primary             BOOLEAN NOT NULL DEFAULT TRUE,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_company_assets_company FOREIGN KEY (company_id)
        REFERENCES company.companies (id) ON DELETE CASCADE,
    CONSTRAINT chk_company_assets_kind CHECK (asset_kind IN ('LOGO', 'COVER')),
    CONSTRAINT chk_company_assets_format CHECK (source_format IN ('WEBP', 'SVG', 'PNG', 'JPEG', 'GIF')),
    CONSTRAINT chk_company_assets_file_size CHECK (file_size_bytes >= 0),
    CONSTRAINT chk_company_assets_original_dimensions CHECK (
        (original_width IS NULL AND original_height IS NULL)
        OR (original_width > 0 AND original_height > 0)
    ),
    CONSTRAINT chk_company_assets_normalized_dimensions CHECK (
        (normalized_width IS NULL AND normalized_height IS NULL)
        OR (normalized_width > 0 AND normalized_height > 0)
    )
);

CREATE INDEX IF NOT EXISTS idx_company_assets_company_id ON company.company_assets (company_id);
CREATE INDEX IF NOT EXISTS idx_company_assets_company_name ON company.company_assets (company_name);
CREATE UNIQUE INDEX IF NOT EXISTS uq_company_assets_sha256 ON company.company_assets (sha256);
CREATE UNIQUE INDEX IF NOT EXISTS uq_company_assets_primary
    ON company.company_assets (company_name, asset_kind)
    WHERE is_primary;
