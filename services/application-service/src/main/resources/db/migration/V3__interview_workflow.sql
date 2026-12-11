CREATE TABLE application.interviews (
    id UUID PRIMARY KEY,
    application_id UUID NOT NULL REFERENCES application.applications(id),
    company_id UUID NOT NULL,
    applicant_id UUID NOT NULL,
    start_time TIMESTAMPTZ NOT NULL,
    end_time TIMESTAMPTZ NOT NULL CHECK (end_time > start_time),
    status VARCHAR(20) NOT NULL CHECK (status IN ('scheduled','cancelled','completed')),
    invitation_status VARCHAR(20) NOT NULL CHECK (invitation_status IN ('draft','pending','accepted','declined')),
    version BIGINT NOT NULL CHECK (version >= 0),
    document JSONB NOT NULL,
    CHECK (document->>'id' = id::text AND document->>'applicationId' = application_id::text
        AND document->>'companyId' = company_id::text AND document->>'applicantId' = applicant_id::text)
);
CREATE INDEX idx_interviews_application ON application.interviews(application_id, start_time, id);
CREATE INDEX idx_interviews_company_time ON application.interviews(company_id, start_time, id);
CREATE INDEX idx_interviews_candidate_time ON application.interviews(applicant_id, start_time, end_time)
    WHERE status = 'scheduled' AND invitation_status IN ('pending','accepted');

CREATE TABLE application.interview_history (
    id UUID PRIMARY KEY,
    interview_id UUID NOT NULL REFERENCES application.interviews(id),
    interview_version BIGINT NOT NULL,
    document JSONB NOT NULL,
    UNIQUE(interview_id, interview_version)
);
CREATE INDEX idx_interview_history_timeline ON application.interview_history(interview_id, interview_version);

CREATE TABLE application.interview_requests (
    actor_id UUID NOT NULL,
    request_key VARCHAR(200) NOT NULL,
    fingerprint CHAR(64) NOT NULL,
    response JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY(actor_id, request_key)
);

-- Full documents are necessary for CDC updates to JSONB/TOAST values.
ALTER TABLE application.interviews REPLICA IDENTITY FULL;
ALTER TABLE application.interview_history REPLICA IDENTITY FULL;
