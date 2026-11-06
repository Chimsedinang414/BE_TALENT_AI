CREATE TABLE application.applications (
    id UUID PRIMARY KEY,
    job_id UUID NOT NULL,
    company_id UUID NOT NULL,
    applicant_id UUID NOT NULL,
    resume_id UUID NOT NULL,
    resume_object_key VARCHAR(1024) NOT NULL,
    resume_file_name VARCHAR(255) NOT NULL,
    resume_content_type VARCHAR(150) NOT NULL,
    resume_size_bytes BIGINT NOT NULL CHECK (resume_size_bytes > 0 AND resume_size_bytes <= 5242880),
    resume_version INTEGER NOT NULL CHECK (resume_version > 0),
    job_snapshot JSONB NOT NULL,
    applicant_snapshot JSONB NOT NULL,
    cover_letter VARCHAR(10000),
    status VARCHAR(30) NOT NULL DEFAULT 'submitted'
        CHECK (status IN ('submitted','reviewing','shortlisted','interview_scheduled','offered','rejected','withdrawn','hired')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_application_candidate_job UNIQUE (applicant_id, job_id)
);
CREATE INDEX idx_applications_applicant ON application.applications(applicant_id, created_at DESC, id);
CREATE INDEX idx_applications_company_job ON application.applications(company_id, job_id, created_at DESC, id);
CREATE TABLE application.status_history (
    id UUID PRIMARY KEY,
    application_id UUID NOT NULL REFERENCES application.applications(id),
    previous_status VARCHAR(30),
    new_status VARCHAR(30) NOT NULL,
    changed_by UUID NOT NULL,
    note VARCHAR(2000),
    created_at TIMESTAMPTZ NOT NULL,
    application_version BIGINT NOT NULL,
    UNIQUE (application_id, application_version)
);
CREATE INDEX idx_application_history ON application.status_history(application_id, application_version);
-- Compatible with the table provisioned by infrastructure for an existing local volume.
CREATE TABLE IF NOT EXISTS application.outbox (
    id BIGSERIAL PRIMARY KEY,
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    retry_count INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_outbox_unpublished ON application.outbox(created_at) WHERE published_at IS NULL;
