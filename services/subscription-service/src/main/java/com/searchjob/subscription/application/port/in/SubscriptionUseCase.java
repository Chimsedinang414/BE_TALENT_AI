package com.searchjob.subscription.application.port.in;

import com.searchjob.subscription.domain.model.SubscriptionView;

import java.time.Instant;
import java.util.UUID;

/**
 * Inbound port: subscription lifecycle use cases.
 */
public interface SubscriptionUseCase {

    /**
     * Returns the caller's current active subscription, auto-provisioning a free one on first visit.
     * Never returns null.
     */
    SubscriptionView getCurrentSubscription(UUID userId);

    /**
     * Activates or renews a subscription after a successful payment.
     * Idempotent — replaying the same orderId is safe.
     *
     * @param userId      beneficiary user
     * @param planIdOrCode plan identifier (UUID string or plan code)
     * @param orderId     payment order UUID (may be null for admin provisioning)
     * @param paymentTime timestamp of the payment event
     */
    void activateSubscription(UUID userId, String userEmail, String planIdOrCode,
                              UUID orderId, Instant paymentTime);

    /**
     * Marks overdue subscriptions as EXPIRED and enqueues lifecycle events for those updated.
     * Returns how many subscriptions were updated.
     */
    int expireOverdueSubscriptions();

    default void activateCompanySubscription(UUID companyId, UUID userId, String userEmail, String planIdOrCode,
                                              UUID orderId, Instant paymentTime,
                                              com.searchjob.subscription.domain.model.Plan purchasedPlan) {
        activateSubscription(userId, userEmail, planIdOrCode, orderId, paymentTime);
    }
}
