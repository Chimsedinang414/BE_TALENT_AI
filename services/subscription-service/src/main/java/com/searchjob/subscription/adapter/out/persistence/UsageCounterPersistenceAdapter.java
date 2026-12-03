package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.adapter.out.persistence.repository.SubscriptionRepository;
import com.searchjob.subscription.adapter.out.persistence.repository.UsageCounterRepository;
import com.searchjob.subscription.application.port.out.UsageCounterRepositoryPort;
import com.searchjob.subscription.domain.model.UsageCounter;

import java.util.Optional;
import java.util.UUID;

/**
 * Outbound persistence adapter for UsageCounter.
 */
public class UsageCounterPersistenceAdapter implements UsageCounterRepositoryPort {

    private final UsageCounterRepository usageCounterRepository;
    private final SubscriptionRepository subscriptionRepository;

    public UsageCounterPersistenceAdapter(UsageCounterRepository usageCounterRepository,
                                          SubscriptionRepository subscriptionRepository) {
        this.usageCounterRepository = usageCounterRepository;
        this.subscriptionRepository = subscriptionRepository;
    }

    @Override
    public Optional<UsageCounter> findBySubscriptionIdAndFeatureKeyWithLock(UUID subscriptionId, String featureKey) {
        return usageCounterRepository.findBySubscriptionIdAndFeatureKeyWithLock(subscriptionId, featureKey)
                .map(SubscriptionPersistenceMapper::toDomain);
    }

    @Override
    public Optional<UsageCounter> findBySubscriptionIdAndFeatureKey(UUID subscriptionId, String featureKey) {
        return usageCounterRepository.findBySubscriptionIdAndFeatureKey(subscriptionId, featureKey)
                .map(SubscriptionPersistenceMapper::toDomain);
    }

    @Override
    public UsageCounter save(UsageCounter counter) {
        var subscription = subscriptionRepository.getReferenceById(counter.getSubscriptionId());
        return SubscriptionPersistenceMapper.toDomain(
                usageCounterRepository.saveAndFlush(SubscriptionPersistenceMapper.toEntity(counter, subscription)));
    }
}
