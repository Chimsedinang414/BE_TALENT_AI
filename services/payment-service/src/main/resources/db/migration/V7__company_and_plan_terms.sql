ALTER TABLE payment.orders ADD COLUMN company_id UUID;
ALTER TABLE payment.orders ADD COLUMN plan_snapshot JSONB;
CREATE INDEX idx_orders_company_created ON payment.orders(company_id, created_at DESC);
-- Existing orders remain readable. Backfill only using a verified user/company mapping;
-- never invent a company UUID for an unresolved historical payment.
