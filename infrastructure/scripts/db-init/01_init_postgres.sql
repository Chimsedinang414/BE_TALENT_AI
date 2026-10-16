-- ============================================
-- Search Job Platform — Database Initialization
-- ============================================
-- This script runs automatically via PostgreSQL docker-entrypoint-initdb.d
-- It creates all databases, schemas, and service users with minimal privileges.
--
-- IMPORTANT: In production, use a secret manager for passwords.
-- These are dev-only defaults.

-- ================================================
-- 1. Auth Service
-- ================================================
CREATE DATABASE searchjob_auth;
CREATE USER svc_auth WITH PASSWORD 'auth_dev_password';
GRANT CONNECT ON DATABASE searchjob_auth TO svc_auth;

\c searchjob_auth

CREATE SCHEMA IF NOT EXISTS auth;

GRANT USAGE ON SCHEMA auth TO svc_auth;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA auth TO svc_auth;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA auth TO svc_auth;

ALTER DEFAULT PRIVILEGES IN SCHEMA auth
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO svc_auth;
ALTER DEFAULT PRIVILEGES IN SCHEMA auth
    GRANT USAGE, SELECT ON SEQUENCES TO svc_auth;

-- Outbox table for reliable event publishing
CREATE TABLE auth.outbox (
    id              BIGSERIAL PRIMARY KEY,
    aggregate_type  VARCHAR(100) NOT NULL,
    aggregate_id    VARCHAR(100) NOT NULL,
    event_type      VARCHAR(100) NOT NULL,
    payload         JSONB NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    published_at    TIMESTAMPTZ,
    retry_count     INT NOT NULL DEFAULT 0
);

CREATE INDEX idx_outbox_unpublished ON auth.outbox (created_at)
    WHERE published_at IS NULL;

-- ================================================
-- 2. Company Service
-- ================================================
\c postgres

CREATE DATABASE searchjob_company;
CREATE USER svc_company WITH PASSWORD 'company_dev_password';
GRANT CONNECT ON DATABASE searchjob_company TO svc_company;

\c searchjob_company

CREATE SCHEMA IF NOT EXISTS company;

GRANT USAGE ON SCHEMA company TO svc_company;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA company TO svc_company;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA company TO svc_company;

ALTER DEFAULT PRIVILEGES IN SCHEMA company
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO svc_company;
ALTER DEFAULT PRIVILEGES IN SCHEMA company
    GRANT USAGE, SELECT ON SEQUENCES TO svc_company;

CREATE TABLE company.outbox (
    id              BIGSERIAL PRIMARY KEY,
    aggregate_type  VARCHAR(100) NOT NULL,
    aggregate_id    VARCHAR(100) NOT NULL,
    event_type      VARCHAR(100) NOT NULL,
    payload         JSONB NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    published_at    TIMESTAMPTZ,
    retry_count     INT NOT NULL DEFAULT 0
);

CREATE INDEX idx_outbox_unpublished ON company.outbox (created_at)
    WHERE published_at IS NULL;

-- ================================================
-- 3. Job Posting Service
-- ================================================
\c postgres

CREATE DATABASE searchjob_jobs;
CREATE USER svc_jobs WITH PASSWORD 'jobs_dev_password';
GRANT CONNECT ON DATABASE searchjob_jobs TO svc_jobs;

\c searchjob_jobs

CREATE SCHEMA IF NOT EXISTS jobs;

GRANT USAGE ON SCHEMA jobs TO svc_jobs;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA jobs TO svc_jobs;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA jobs TO svc_jobs;

ALTER DEFAULT PRIVILEGES IN SCHEMA jobs
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO svc_jobs;
ALTER DEFAULT PRIVILEGES IN SCHEMA jobs
    GRANT USAGE, SELECT ON SEQUENCES TO svc_jobs;

CREATE TABLE jobs.outbox (
    id              BIGSERIAL PRIMARY KEY,
    aggregate_type  VARCHAR(100) NOT NULL,
    aggregate_id    VARCHAR(100) NOT NULL,
    event_type      VARCHAR(100) NOT NULL,
    payload         JSONB NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    published_at    TIMESTAMPTZ,
    retry_count     INT NOT NULL DEFAULT 0
);

CREATE INDEX idx_outbox_unpublished ON jobs.outbox (created_at)
    WHERE published_at IS NULL;

-- ================================================
-- 4. Application Service
-- ================================================
\c postgres

CREATE DATABASE searchjob_applications;
CREATE USER svc_application WITH PASSWORD 'application_dev_password';
GRANT CONNECT ON DATABASE searchjob_applications TO svc_application;

\c searchjob_applications

CREATE SCHEMA IF NOT EXISTS application;

GRANT USAGE ON SCHEMA application TO svc_application;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA application TO svc_application;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA application TO svc_application;

ALTER DEFAULT PRIVILEGES IN SCHEMA application
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO svc_application;
ALTER DEFAULT PRIVILEGES IN SCHEMA application
    GRANT USAGE, SELECT ON SEQUENCES TO svc_application;

CREATE TABLE application.outbox (
    id              BIGSERIAL PRIMARY KEY,
    aggregate_type  VARCHAR(100) NOT NULL,
    aggregate_id    VARCHAR(100) NOT NULL,
    event_type      VARCHAR(100) NOT NULL,
    payload         JSONB NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    published_at    TIMESTAMPTZ,
    retry_count     INT NOT NULL DEFAULT 0
);

CREATE INDEX idx_outbox_unpublished ON application.outbox (created_at)
    WHERE published_at IS NULL;

-- ================================================
-- 5. Payment Service
-- ================================================
\c postgres

CREATE DATABASE searchjob_payments;
CREATE USER svc_payment WITH PASSWORD 'payment_dev_password';
GRANT CONNECT ON DATABASE searchjob_payments TO svc_payment;

\c searchjob_payments

CREATE SCHEMA IF NOT EXISTS payment;

GRANT USAGE ON SCHEMA payment TO svc_payment;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA payment TO svc_payment;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA payment TO svc_payment;

ALTER DEFAULT PRIVILEGES IN SCHEMA payment
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO svc_payment;
ALTER DEFAULT PRIVILEGES IN SCHEMA payment
    GRANT USAGE, SELECT ON SEQUENCES TO svc_payment;

CREATE TABLE payment.outbox (
    id              BIGSERIAL PRIMARY KEY,
    aggregate_type  VARCHAR(100) NOT NULL,
    aggregate_id    VARCHAR(100) NOT NULL,
    event_type      VARCHAR(100) NOT NULL,
    payload         JSONB NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    published_at    TIMESTAMPTZ,
    retry_count     INT NOT NULL DEFAULT 0
);

CREATE INDEX idx_outbox_unpublished ON payment.outbox (created_at)
    WHERE published_at IS NULL;

-- ================================================
-- Revoke public access (defense in depth)
-- ================================================
\c postgres

REVOKE CONNECT ON DATABASE searchjob_auth FROM PUBLIC;
REVOKE CONNECT ON DATABASE searchjob_company FROM PUBLIC;
REVOKE CONNECT ON DATABASE searchjob_jobs FROM PUBLIC;
REVOKE CONNECT ON DATABASE searchjob_applications FROM PUBLIC;
REVOKE CONNECT ON DATABASE searchjob_payments FROM PUBLIC;
