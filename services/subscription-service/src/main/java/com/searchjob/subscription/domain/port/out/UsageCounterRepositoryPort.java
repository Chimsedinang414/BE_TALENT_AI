package com.searchjob.subscription.domain.port.out;

import com.searchjob.subscription.entity.UsageCounter;
import com.searchjob.subscription.entity.Subscription;

import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port: usage counter persistence with pessimistic locking support.
 */
public interface UsageCounterRepositoryPort {

    /** Fetches the counter with a database row-level lock (FOR UPDATE). */
    Optional<UsageCounter> findBySubscriptionIdAndFeatureKeyWithLock(UUID subscriptionId, String featureKey);

    Optional<UsageCounter> findBySubscriptionIdAndFeatureKey(UUID subscriptionId, String featureKey);

    UsageCounter save(UsageCounter counter);
}
