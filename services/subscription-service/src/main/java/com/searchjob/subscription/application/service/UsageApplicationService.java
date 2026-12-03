package com.searchjob.subscription.application.service;

import com.searchjob.subscription.domain.model.UsageResult;
import com.searchjob.subscription.application.port.in.UsageUseCase;
import com.searchjob.subscription.application.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.application.port.out.TransactionPort;
import com.searchjob.subscription.application.port.out.UsageCounterRepositoryPort;
import com.searchjob.subscription.domain.exception.QuotaExceededException;
import com.searchjob.subscription.domain.exception.SubscriptionNotFoundException;
import com.searchjob.subscription.domain.model.Plan;
import com.searchjob.subscription.domain.model.PlanFeature;
import com.searchjob.subscription.domain.model.Subscription;
import com.searchjob.subscription.domain.model.UsageCounter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.UUID;

/**
 * Application service: quota consumption for internal callers.
 * No Spring annotations — wired by composition root.
 */
public class UsageApplicationService implements UsageUseCase {

    private static final Logger log = LoggerFactory.getLogger(UsageApplicationService.class);

    private final SubscriptionRepositoryPort subscriptionRepository;
    private final UsageCounterRepositoryPort usageCounterRepository;
    private final TransactionPort transactionPort;

    public UsageApplicationService(SubscriptionRepositoryPort subscriptionRepository,
                                   UsageCounterRepositoryPort usageCounterRepository) {
        this(subscriptionRepository, usageCounterRepository, TransactionPort.direct());
    }

    public UsageApplicationService(SubscriptionRepositoryPort subscriptionRepository,
                                   UsageCounterRepositoryPort usageCounterRepository,
                                   TransactionPort transactionPort) {
        this.subscriptionRepository = subscriptionRepository;
        this.usageCounterRepository = usageCounterRepository;
        this.transactionPort = transactionPort != null ? transactionPort : TransactionPort.direct();
    }

    @Override
    public UsageResult consumeUsage(UUID userId, String featureKey, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero");
        }
        return transactionPort.inTransaction(() -> consumeUsageInTransaction(userId, featureKey, quantity));
    }

    private UsageResult consumeUsageInTransaction(UUID userId, String featureKey, int quantity) {
        Instant now = Instant.now();
        Subscription subscription = subscriptionRepository.findCurrentActiveByUserIdWithLock(userId, now)
                .orElseThrow(() -> new SubscriptionNotFoundException(
                        "Không tìm thấy subscription đang hoạt động cho user: " + userId));

        String limitVal = findLimitValue(subscription, featureKey);

        if ("UNLIMITED".equalsIgnoreCase(limitVal)) {
            UsageCounter counter = getOrCreateCounter(subscription, featureKey, now);
            counter.increment(quantity);
            UsageCounter saved = usageCounterRepository.save(counter);
            return new UsageResult(featureKey, saved.getUsedCount(), Integer.MAX_VALUE, Integer.MAX_VALUE, true);
        }

        if ("true".equalsIgnoreCase(limitVal)) {
            return new UsageResult(featureKey, 1, 1, 1, false);
        }
        if ("false".equalsIgnoreCase(limitVal)) {
            throw new QuotaExceededException("Tính năng " + featureKey + " không được bật trong gói hiện tại",
                    featureKey, 0, 0);
        }

        try {
            int baseLimit = Integer.parseInt(limitVal);
            UsageCounter counter = getOrCreateCounter(subscription, featureKey, now);
            int effective = baseLimit + counter.getBonusLimit();
            int used = counter.getUsedCount();

            if (used + quantity > effective) {
                throw new QuotaExceededException("Đã vượt hạn mức " + featureKey + ": " + used + "/" + effective,
                        featureKey, effective, used);
            }

            counter.increment(quantity);
            UsageCounter saved = usageCounterRepository.save(counter);
            int newUsed = saved.getUsedCount();
            int remaining = Math.max(0, effective - newUsed);
            log.info("Consumed {} units of {} for user {}. Remaining: {}", quantity, featureKey, userId, remaining);
            return new UsageResult(featureKey, newUsed, remaining, effective, false);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "Invalid quota limit configuration '" + limitVal + "' for feature " + featureKey, e);
        }
    }

    private String findLimitValue(Subscription subscription, String featureKey) {
        Plan plan = subscription.getPlan();
        for (PlanFeature feature : plan.features()) {
            if (featureKey.equals(feature.featureKey())) {
                return feature.limitValue();
            }
        }
        return "0";
    }

    private UsageCounter getOrCreateCounter(Subscription subscription, String featureKey, Instant now) {
        return usageCounterRepository
                .findBySubscriptionIdAndFeatureKeyWithLock(subscription.getId(), featureKey)
                .orElseGet(() -> {
                    UsageCounter counter = new UsageCounter(
                            null, subscription.getId(), featureKey, 0, 0,
                            subscription.getStartedAt() != null ? subscription.getStartedAt() : now,
                            subscription.getExpiresAt());
                    return usageCounterRepository.save(counter);
                });
    }
}
