-- Infrastructure bootstrap creates payload as JSONB, while the payment entity
-- and its standalone V1 schema use TEXT. Preserve existing events as JSON text.
ALTER TABLE payment.outbox ALTER COLUMN payload TYPE TEXT USING payload::text;
