-- [Fix M-02] Store user_email on payment.orders so PaymentCompletedEvent / PaymentFailedEvent
-- includes recipientEmail for notification-service payment confirmation emails.
ALTER TABLE payment.orders
    ADD COLUMN IF NOT EXISTS user_email VARCHAR(255);
