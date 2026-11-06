-- Enforce uniqueness for concurrent writes as well as API prechecks.
CREATE UNIQUE INDEX uk_skills_normalized_name ON jobs.skills (lower(btrim(skill_name)));
