-- [Fix M-01] Partial unique index to prevent concurrent FREE subscription provisioning race condition.
-- Only one ACTIVE subscription per user is allowed at any time.
-- If two concurrent requests try to insert simultaneously, the database enforces uniqueness
-- and Spring's DataIntegrityViolationException is caught by SubscriptionPersistenceAdapter.save().

CREATE UNIQUE INDEX IF NOT EXISTS uq_subscription_active_per_user
    ON subscription.subscriptions (user_id)
    WHERE status = 'ACTIVE';
