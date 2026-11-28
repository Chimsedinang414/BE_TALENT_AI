package com.searchjob.subscription.application.service;

import com.searchjob.subscription.domain.model.UsageResult;
import com.searchjob.subscription.domain.port.in.UsageUseCase;
import com.searchjob.subscription.domain.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.domain.port.out.UsageCounterRepositoryPort;
import com.searchjob.subscription.entity.Plan;
import com.searchjob.subscription.entity.PlanFeature;
import com.searchjob.subscription.entity.Subscription;
import com.searchjob.subscription.entity.UsageCounter;
import com.searchjob.subscription.exception.QuotaExceededException;
import com.searchjob.subscription.exception.SubscriptionNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Application service: quota consumption for internal callers.
 * No Spring annotations — wired by composition root.
 */
public class UsageApplicationService implements UsageUseCase {

    private static final Logger log = LoggerFactory.getLogger(UsageApplicationService.class);

    private final SubscriptionRepositoryPort subscriptionRepository;
    private final UsageCounterRepositoryPort usageCounterRepository;

    public UsageApplicationService(SubscriptionRepositoryPort subscriptionRepository,
                                   UsageCounterRepositoryPort usageCounterRepository) {
        this.subscriptionRepository = subscriptionRepository;
        this.usageCounterRepository = usageCounterRepository;
    }

    @Override
    public UsageResult consumeUsage(UUID userId, String featureKey, int quantity) {
        Instant now = Instant.now();
        Subscription subscription = subscriptionRepository.findCurrentActiveByUserId(userId, now)
                .orElseThrow(() -> new SubscriptionNotFoundException(
                        "Không tìm thấy subscription đang hoạt động cho user: " + userId));

        String limitVal = findLimitValue(subscription, featureKey);

        if ("UNLIMITED".equalsIgnoreCase(limitVal)) {
            UsageCounter counter = getOrCreateCounter(subscription, featureKey, now);
            counter.increment(quantity);
            usageCounterRepository.save(counter);
            return new UsageResult(featureKey, counter.getUsedCount(), Integer.MAX_VALUE, Integer.MAX_VALUE, true);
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
            usageCounterRepository.save(counter);
            int newUsed = counter.getUsedCount();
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
        if (plan.getFeatures() != null) {
            for (PlanFeature feature : plan.getFeatures()) {
                if (featureKey.equals(feature.getFeatureKey())) {
                    return feature.getLimitValue();
                }
            }
        }
        return "0";
    }

    private UsageCounter getOrCreateCounter(Subscription subscription, String featureKey, Instant now) {
        return usageCounterRepository
                .findBySubscriptionIdAndFeatureKeyWithLock(subscription.getId(), featureKey)
                .orElseGet(() -> {
                    UsageCounter counter = new UsageCounter(
                            subscription, featureKey, 0,
                            subscription.getStartedAt() != null ? subscription.getStartedAt() : now,
                            subscription.getExpiresAt());
                    return usageCounterRepository.save(counter);
                });
    }
}
