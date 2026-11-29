\set ON_ERROR_STOP on

-- Legacy infrastructure schema: pending/published events must survive conversion.
BEGIN;
CREATE SCHEMA payment;
CREATE TABLE payment.outbox (
    id BIGSERIAL PRIMARY KEY,
    payload JSONB NOT NULL,
    published_at TIMESTAMPTZ,
    retry_count INTEGER NOT NULL DEFAULT 0
);
INSERT INTO payment.outbox(payload, published_at, retry_count) VALUES
    ('{"message":"CV tiếng Việt","nested":{"paid":false},"amount":123.45}', NULL, 2),
    ('{"event":"published","items":[1,2,3]}', '2026-01-01T00:00:00Z', 0);
\i /migrations/V4__normalize_outbox_payload.sql
DO $$ BEGIN
    IF (SELECT data_type FROM information_schema.columns WHERE table_schema='payment' AND table_name='outbox' AND column_name='payload') <> 'text' THEN
        RAISE EXCEPTION 'Legacy payload was not converted to TEXT';
    END IF;
    IF (SELECT count(*) FROM payment.outbox) <> 2 OR
       (SELECT count(*) FROM payment.outbox WHERE published_at IS NULL AND retry_count=2) <> 1 THEN
        RAISE EXCEPTION 'Outbox rows or delivery state changed';
    END IF;
    IF (SELECT payload::jsonb FROM payment.outbox WHERE id=1) <>
       '{"message":"CV tiếng Việt","nested":{"paid":false},"amount":123.45}'::jsonb THEN
        RAISE EXCEPTION 'Nested/Unicode JSON payload was changed';
    END IF;
END $$;
INSERT INTO payment.outbox(payload) VALUES ('{"newTextEvent":true}');
ROLLBACK;

-- The standalone service schema already uses TEXT and must remain compatible.
BEGIN;
CREATE SCHEMA payment;
CREATE TABLE payment.outbox(id BIGSERIAL PRIMARY KEY, payload TEXT NOT NULL);
INSERT INTO payment.outbox(payload) VALUES ('{"existingTextEvent":true}');
\i /migrations/V4__normalize_outbox_payload.sql
DO $$ BEGIN
    IF (SELECT payload FROM payment.outbox WHERE id=1) <> '{"existingTextEvent":true}' THEN
        RAISE EXCEPTION 'Existing text payload was changed';
    END IF;
END $$;
ROLLBACK;
SELECT 'Payment outbox migration verified for legacy JSONB and standalone TEXT schemas' AS result;
