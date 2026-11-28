package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.domain.port.out.UsageCounterRepositoryPort;
import com.searchjob.subscription.entity.UsageCounter;
import com.searchjob.subscription.repository.UsageCounterRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Outbound persistence adapter for UsageCounter.
 */
public class UsageCounterPersistenceAdapter implements UsageCounterRepositoryPort {

    private final UsageCounterRepository usageCounterRepository;

    public UsageCounterPersistenceAdapter(UsageCounterRepository usageCounterRepository) {
        this.usageCounterRepository = usageCounterRepository;
    }

    @Override
    public Optional<UsageCounter> findBySubscriptionIdAndFeatureKeyWithLock(UUID subscriptionId, String featureKey) {
        return usageCounterRepository.findBySubscriptionIdAndFeatureKeyWithLock(subscriptionId, featureKey);
    }

    @Override
    public Optional<UsageCounter> findBySubscriptionIdAndFeatureKey(UUID subscriptionId, String featureKey) {
        return usageCounterRepository.findBySubscriptionIdAndFeatureKey(subscriptionId, featureKey);
    }

    @Override
    public UsageCounter save(UsageCounter counter) {
        return usageCounterRepository.save(counter);
    }
}
