#!/bin/sh
set -eu
# Run after the owning service has created/migrated its schema. Existing data is retained.
case "${CDC_SERVICE:?Set CDC_SERVICE to company or jobs}" in
  company) role=svc_company_cdc; schema=company; publication=company_cqrs; tables='company.companies, company.industries, company.locations' ;;
  jobs) role=svc_jobs_cdc; schema=jobs; publication=jobs_cqrs; tables='jobs.job_posts, jobs.job_requirement_skills, jobs.job_post_locations, jobs.skills, jobs.job_categories, jobs.company_visibility, jobs.user_visibility' ;;
  *) echo 'CDC_SERVICE must be company or jobs' >&2; exit 1 ;;
esac
export PGPASSWORD="$POSTGRES_ADMIN_PASSWORD"
export PGHOST="${CDC_ADMIN_HOST:-postgres}" PGPORT="${CDC_ADMIN_PORT:-5432}"
export PGUSER="${CDC_ADMIN_USER:-postgres}" PGDATABASE="${CDC_DB_NAME:?Set CDC_DB_NAME}"
psql -v ON_ERROR_STOP=1 -v cdc_role="$role" -v cdc_password="${CDC_DB_PASSWORD:?Set CDC_DB_PASSWORD}" -v cdc_schema="$schema" -v publication="$publication" -v tables="$tables" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN REPLICATION', :'cdc_role')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'cdc_role') \gexec
SELECT format('ALTER ROLE %I WITH LOGIN REPLICATION PASSWORD %L', :'cdc_role', :'cdc_password') \gexec
SELECT format('GRANT CONNECT ON DATABASE %I TO %I', current_database(), :'cdc_role') \gexec
SELECT format('GRANT USAGE ON SCHEMA %I TO %I', :'cdc_schema', :'cdc_role') \gexec
SELECT format('GRANT SELECT ON %s TO %I', :'tables', :'cdc_role') \gexec
SELECT format('ALTER TABLE %s REPLICA IDENTITY FULL', btrim(table_name)) FROM unnest(string_to_array(:'tables', ',')) AS table_name \gexec
SELECT format('CREATE PUBLICATION %I FOR TABLE %s', :'publication', :'tables')
WHERE NOT EXISTS (SELECT 1 FROM pg_publication WHERE pubname = :'publication') \gexec
SELECT format('ALTER PUBLICATION %I SET TABLE %s', :'publication', :'tables') \gexec
SQL
