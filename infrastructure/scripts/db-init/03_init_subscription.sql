-- Applied on fresh PostgreSQL volumes and by subscription-db-init on existing volumes.
-- Preserve existing data; credentials are supplied through the container environment.
\connect postgres
\getenv sub_db_password SUB_DB_PASSWORD
SELECT length(:'sub_db_password') > 0 AS subscription_password_configured \gset
\if :subscription_password_configured
\else
    \echo 'Set SUB_DB_PASSWORD before initializing subscription-service'
    \quit 1
\endif

SELECT 'CREATE ROLE svc_subscription LOGIN'
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'svc_subscription') \gexec
ALTER ROLE svc_subscription WITH LOGIN PASSWORD :'sub_db_password';
SELECT 'CREATE DATABASE searchjob_subscriptions'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'searchjob_subscriptions') \gexec
REVOKE CONNECT ON DATABASE searchjob_subscriptions FROM PUBLIC;
GRANT CONNECT ON DATABASE searchjob_subscriptions TO svc_subscription;

\connect searchjob_subscriptions
CREATE SCHEMA IF NOT EXISTS subscription AUTHORIZATION svc_subscription;
GRANT USAGE, CREATE ON SCHEMA subscription TO svc_subscription;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA subscription TO svc_subscription;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA subscription TO svc_subscription;
ALTER DEFAULT PRIVILEGES IN SCHEMA subscription
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO svc_subscription;
ALTER DEFAULT PRIVILEGES IN SCHEMA subscription
    GRANT USAGE, SELECT ON SEQUENCES TO svc_subscription;
