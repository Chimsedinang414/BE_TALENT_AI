package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.domain.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.entity.Subscription;
import com.searchjob.subscription.entity.SubscriptionStatus;
import com.searchjob.subscription.repository.SubscriptionRepository;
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

    public SubscriptionPersistenceAdapter(SubscriptionRepository subscriptionRepository) {
        this.subscriptionRepository = subscriptionRepository;
    }

    @Override
    public Optional<Subscription> findCurrentActiveByUserId(UUID userId, Instant asOf) {
        return subscriptionRepository.findCurrentActiveByUserId(userId, asOf);
    }

    @Override
    public Optional<Subscription> findByOrderId(UUID orderId) {
        return subscriptionRepository.findByOrderId(orderId);
    }

    @Override
    public Optional<Subscription> findById(UUID id) {
        return subscriptionRepository.findById(id);
    }

    @Override
    public List<Subscription> findExpired(Instant asOf) {
        return subscriptionRepository.findExpiredSubscriptions(SubscriptionStatus.ACTIVE, asOf);
    }

    @Override
    public Subscription save(Subscription subscription) {
        try {
            return subscriptionRepository.save(subscription);
        } catch (DataIntegrityViolationException e) {
            // [M-01] Race condition: concurrent FREE provisioning — read the winner's row
            log.warn("Concurrent free subscription insert for user {}. Reading existing row.", subscription.getUserId());
            return subscriptionRepository
                    .findCurrentActiveByUserId(subscription.getUserId(), Instant.now())
                    .orElseThrow(() -> e);
        }
    }

    @Override
    public int bulkUpdateStatus(List<UUID> ids, SubscriptionStatus newStatus) {
        return subscriptionRepository.bulkUpdateStatus(ids, newStatus);
    }
}
