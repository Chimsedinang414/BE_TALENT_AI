#!/bin/sh
set -eu
# Run after application-service has applied Flyway migrations. Works with existing volumes.
export PGPASSWORD="$POSTGRES_ADMIN_PASSWORD"
export PGHOST="${APP_CDC_ADMIN_HOST:-postgres}" PGPORT="${APP_CDC_ADMIN_PORT:-5432}"
export PGUSER="${APP_CDC_ADMIN_USER:-postgres}" PGDATABASE="${APP_CDC_DB_NAME:-searchjob_applications}"
psql -v ON_ERROR_STOP=1 -v cdc_password="$APP_CDC_DB_PASSWORD" <<'SQL'
SELECT 'CREATE ROLE svc_application_cdc LOGIN REPLICATION'
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'svc_application_cdc') \gexec
ALTER ROLE svc_application_cdc WITH LOGIN REPLICATION PASSWORD :'cdc_password';
SELECT format('GRANT CONNECT ON DATABASE %I TO svc_application_cdc', current_database()) \gexec
GRANT USAGE ON SCHEMA application TO svc_application_cdc;
GRANT SELECT ON application.applications, application.status_history, application.interviews, application.interview_history TO svc_application_cdc;
ALTER TABLE application.applications REPLICA IDENTITY FULL;
ALTER TABLE application.status_history REPLICA IDENTITY FULL;
ALTER TABLE application.interviews REPLICA IDENTITY FULL;
ALTER TABLE application.interview_history REPLICA IDENTITY FULL;
SELECT 'CREATE PUBLICATION application_cqrs FOR TABLE application.applications, application.status_history'
WHERE NOT EXISTS (SELECT 1 FROM pg_publication WHERE pubname = 'application_cqrs') \gexec
ALTER PUBLICATION application_cqrs SET TABLE application.applications, application.status_history, application.interviews, application.interview_history;
SQL
