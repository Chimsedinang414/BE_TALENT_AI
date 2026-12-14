-- Auth's admin-search migration needs pg_trgm, which the runtime role cannot install.
-- Prepare it as the bootstrap administrator for both fresh and existing local volumes.
\connect searchjob_auth
CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA auth;
