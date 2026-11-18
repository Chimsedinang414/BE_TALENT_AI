-- Company verification is durable; only a legal-identity change invalidates it.
ALTER TABLE jobs.company_visibility DROP CONSTRAINT chk_company_visibility_window;
ALTER TABLE jobs.company_visibility DROP COLUMN valid_until;
