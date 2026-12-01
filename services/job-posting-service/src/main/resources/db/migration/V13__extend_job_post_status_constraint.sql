ALTER TABLE jobs.job_posts
    DROP CONSTRAINT IF EXISTS job_posts_post_status_check;

ALTER TABLE jobs.job_posts
    ADD CONSTRAINT chk_job_posts_post_status
    CHECK (post_status IN ('DRAFT','PENDING_REVIEW','ACTIVE','REJECTED','PAUSED','CLOSED','EXPIRED','HIDDEN'));
