-- These service migrations extend outbox tables created by infrastructure bootstrap.
-- Give each local service ownership of its own table before Flyway runs.
\connect searchjob_applications
ALTER TABLE application.outbox OWNER TO svc_application;

\connect searchjob_payments
ALTER TABLE payment.outbox OWNER TO svc_payment;
