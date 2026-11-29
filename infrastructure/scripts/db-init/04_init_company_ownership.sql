-- Company-service uses Hibernate to bootstrap/extend its local schema.
-- Infrastructure-created company tables must be owned by that service so it can migrate them.
\connect searchjob_company
ALTER TABLE company.companies OWNER TO svc_company;
ALTER TABLE company.industries OWNER TO svc_company;
ALTER TABLE company.locations OWNER TO svc_company;
ALTER TABLE company.company_assets OWNER TO svc_company;
