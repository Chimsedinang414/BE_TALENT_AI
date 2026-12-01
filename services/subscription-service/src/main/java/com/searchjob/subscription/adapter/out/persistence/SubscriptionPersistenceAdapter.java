package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.adapter.out.persistence.repository.PlanRepository;
import com.searchjob.subscription.adapter.out.persistence.repository.SubscriptionRepository;
import com.searchjob.subscription.application.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.domain.model.Subscription;
import com.searchjob.subscription.domain.model.SubscriptionStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound persistence adapter for Subscription.
 *
 * <p>Handles the M-01 race condition: when two concurrent first-time calls try to
 * insert a FREE subscription simultaneously, only one succeeds; the loser catches the
 * {@code DataIntegrityViolationException} from {@code uq_subscription_active_per_user}
 * and reads the winner's row instead.
 */
public class SubscriptionPersistenceAdapter implements SubscriptionRepositoryPort {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionPersistenceAdapter.class);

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
        try {
            var plan = planRepository.getReferenceById(subscription.getPlan().id());
            subscriptionRepository.save(SubscriptionPersistenceMapper.toEntity(subscription, plan));
            return subscription;
        } catch (DataIntegrityViolationException e) {
            // [M-01] Race condition: concurrent FREE provisioning — read the winner's row
            log.warn("Concurrent free subscription insert for user {}. Reading existing row.", subscription.getUserId());
            return subscriptionRepository
                    .findCurrentActiveByUserId(subscription.getUserId(), Instant.now())
                    .map(SubscriptionPersistenceMapper::toDomain)
                    .orElseThrow(() -> e);
        }
    }

    @Override
    public int bulkUpdateStatus(List<UUID> ids, SubscriptionStatus newStatus) {
        return subscriptionRepository.bulkUpdateStatus(
                ids, com.searchjob.subscription.adapter.out.persistence.entity.SubscriptionStatus.valueOf(newStatus.name()));
    }
}
