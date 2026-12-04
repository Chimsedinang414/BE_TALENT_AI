package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.adapter.out.persistence.repository.PlanRepository;
import com.searchjob.subscription.adapter.out.persistence.repository.SubscriptionRepository;
import com.searchjob.subscription.application.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.domain.model.Subscription;
import com.searchjob.subscription.domain.model.SubscriptionStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound persistence adapter for Subscription.
 */
public class SubscriptionPersistenceAdapter implements SubscriptionRepositoryPort {

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;

    public SubscriptionPersistenceAdapter(SubscriptionRepository subscriptionRepository, PlanRepository planRepository) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
    }

    @Override
    public Optional<Subscription> findCurrentActiveByUserId(UUID userId, Instant asOf) {
        return subscriptionRepository.findCurrentActiveByUserId(userId, asOf)
                .map(SubscriptionPersistenceMapper::toDomain);
    }

    @Override
    public Optional<Subscription> findCurrentActiveByUserIdWithLock(UUID userId, Instant asOf) {
        return subscriptionRepository.findCurrentActiveByUserIdWithLock(userId, asOf)
                .map(SubscriptionPersistenceMapper::toDomain);
    }

    @Override
    public Optional<Subscription> findByOrderId(UUID orderId) {
        return subscriptionRepository.findByOrderId(orderId).map(SubscriptionPersistenceMapper::toDomain);
    }

    @Override
    public Optional<Subscription> findById(UUID id) {
        return subscriptionRepository.findById(id).map(SubscriptionPersistenceMapper::toDomain);
    }

    @Override
    public List<Subscription> findExpired(Instant asOf) {
        return subscriptionRepository.findExpiredSubscriptions(
                        com.searchjob.subscription.adapter.out.persistence.entity.SubscriptionStatus.ACTIVE, asOf)
                .stream()
                .map(SubscriptionPersistenceMapper::toDomain)
                .toList();
    }

    @Override
    public Subscription save(Subscription subscription) {
        var plan = planRepository.getReferenceById(subscription.getPlan().id());
        var targetStatus = com.searchjob.subscription.adapter.out.persistence.entity.SubscriptionStatus
                .valueOf(subscription.getStatus().name());
        var existingOpt = subscription.getId() != null
                ? subscriptionRepository.findById(subscription.getId())
                : Optional.<com.searchjob.subscription.adapter.out.persistence.entity.Subscription>empty();

        var entity = existingOpt
                .map(existing -> {
                    existing.setPlan(plan);
                    existing.setCompanyId(subscription.getCompanyId());
                    existing.setOrderId(subscription.getOrderId());
                    existing.setStatus(targetStatus);
                    existing.setStartedAt(subscription.getStartedAt());
                    existing.setExpiresAt(subscription.getExpiresAt());
                    return existing;
                })
                .orElseGet(() -> SubscriptionPersistenceMapper.toEntity(subscription, plan));

        // Flush immediately so status transitions (e.g. UPGRADED -> new ACTIVE) respect unique index order.
        var saved = subscriptionRepository.saveAndFlush(entity);
        return SubscriptionPersistenceMapper.toDomain(saved);
    }

    @Override
    public int bulkUpdateStatus(List<UUID> ids, SubscriptionStatus newStatus) {
        return subscriptionRepository.bulkUpdateStatus(
                ids, com.searchjob.subscription.adapter.out.persistence.entity.SubscriptionStatus.valueOf(newStatus.name()));
    }

    @Override
    public int expireOverdueByUserId(UUID userId, Instant asOf) {
        return subscriptionRepository.expireOverdueByUserId(userId, asOf);
    }
}
