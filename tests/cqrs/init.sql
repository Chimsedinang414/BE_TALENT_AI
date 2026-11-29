CREATE SCHEMA application;
CREATE ROLE svc_application_cdc LOGIN REPLICATION PASSWORD 'cqrs_qa_only';
GRANT CONNECT ON DATABASE application_qa_cqrs TO svc_application_cdc;
GRANT USAGE ON SCHEMA application TO svc_application_cdc;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA application GRANT SELECT ON TABLES TO svc_application_cdc;
CREATE PUBLICATION application_cqrs FOR ALL TABLES;
