-- Preserve relationship keys in CDC before-images, including updates and physical deletes.
ALTER TABLE jobs.job_posts REPLICA IDENTITY FULL;
ALTER TABLE jobs.job_requirement_skills REPLICA IDENTITY FULL;
ALTER TABLE jobs.job_post_locations REPLICA IDENTITY FULL;
ALTER TABLE jobs.skills REPLICA IDENTITY FULL;
ALTER TABLE jobs.job_categories REPLICA IDENTITY FULL;
ALTER TABLE jobs.company_visibility REPLICA IDENTITY FULL;
