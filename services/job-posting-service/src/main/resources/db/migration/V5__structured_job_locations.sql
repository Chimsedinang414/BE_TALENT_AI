-- Multiple addresses can produce a legacy display label longer than 500 characters.
ALTER TABLE jobs.job_posts ALTER COLUMN location TYPE TEXT;

CREATE TABLE jobs.locations (
    id BIGINT PRIMARY KEY,
    code VARCHAR(30) NOT NULL,
    name VARCHAR(255) NOT NULL CHECK (btrim(name) <> ''),
    type VARCHAR(20) NOT NULL CHECK (type IN ('PROVINCE', 'DISTRICT', 'WARD')),
    parent_id BIGINT REFERENCES jobs.locations(id),
    UNIQUE (type, code),
    CHECK ((type = 'PROVINCE') = (parent_id IS NULL))
);
CREATE INDEX idx_locations_parent ON jobs.locations(parent_id, name, id);

CREATE TABLE jobs.job_post_locations (
    job_post_id UUID NOT NULL REFERENCES jobs.job_posts(job_post_id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    province_id BIGINT NOT NULL REFERENCES jobs.locations(id),
    district_id BIGINT REFERENCES jobs.locations(id),
    ward_id BIGINT REFERENCES jobs.locations(id),
    address_line VARCHAR(500),
    PRIMARY KEY (job_post_id, position)
);
CREATE INDEX idx_job_locations_province ON jobs.job_post_locations(province_id, job_post_id);
CREATE INDEX idx_job_locations_district ON jobs.job_post_locations(district_id, job_post_id);
CREATE INDEX idx_job_locations_ward ON jobs.job_post_locations(ward_id, job_post_id);
