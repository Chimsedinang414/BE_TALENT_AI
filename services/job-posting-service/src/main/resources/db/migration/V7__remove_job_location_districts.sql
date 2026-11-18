-- Flatten any previously curated three-level catalogs before removing districts.
UPDATE jobs.locations ward
SET parent_id = district.parent_id
FROM jobs.locations district
WHERE ward.type = 'WARD'
  AND ward.parent_id = district.id
  AND district.type = 'DISTRICT';

-- Dropping the column also drops its foreign key and index.
ALTER TABLE jobs.job_post_locations DROP COLUMN district_id;
DELETE FROM jobs.locations WHERE type = 'DISTRICT';
ALTER TABLE jobs.locations DROP CONSTRAINT locations_type_check;
ALTER TABLE jobs.locations ADD CONSTRAINT locations_type_check
    CHECK (type IN ('PROVINCE', 'WARD'));
