package com.searchjob.subscription.application.port.out;

import com.searchjob.subscription.domain.model.Subscription;
import com.searchjob.subscription.domain.model.SubscriptionStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port: subscription persistence operations.
 */
public interface SubscriptionRepositoryPort {

    Optional<Subscription> findCurrentActiveByUserId(UUID userId, Instant asOf);

    /** Fetches the current active subscription with a database row-level write lock (FOR UPDATE). */
    default Optional<Subscription> findCurrentActiveByUserIdWithLock(UUID userId, Instant asOf) {
        return findCurrentActiveByUserId(userId, asOf);
    }

    Optional<Subscription> findByOrderId(UUID orderId);

    Optional<Subscription> findById(UUID id);

    List<Subscription> findExpired(Instant asOf);

    Subscription save(Subscription subscription);

    int bulkUpdateStatus(List<UUID> ids, SubscriptionStatus newStatus);

    /** Marks overdue ACTIVE rows for a user as EXPIRED so active-per-user uniqueness is preserved. */
    default int expireOverdueByUserId(UUID userId, Instant asOf) {
        return 0;
    }
}
