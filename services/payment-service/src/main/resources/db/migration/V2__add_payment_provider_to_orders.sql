ALTER TABLE payment.orders
    ADD COLUMN payment_provider VARCHAR(50) NOT NULL DEFAULT 'PAYOS',
    ADD COLUMN provider_order_id VARCHAR(150);
