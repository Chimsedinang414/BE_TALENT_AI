package com.searchjob.subscription.service;

import com.searchjob.subscription.dto.response.QuotaInfo;
import com.searchjob.subscription.dto.response.SubscriptionResponse;
import com.searchjob.subscription.dto.response.UsageConsumeResponse;
import com.searchjob.subscription.entity.Plan;
import com.searchjob.subscription.entity.PlanFeature;
import com.searchjob.subscription.entity.Subscription;
import com.searchjob.subscription.entity.SubscriptionStatus;
import com.searchjob.subscription.entity.UsageCounter;
import com.searchjob.subscription.exception.QuotaExceededException;
import com.searchjob.subscription.repository.PlanRepository;
import com.searchjob.subscription.repository.SubscriptionRepository;
import com.searchjob.subscription.repository.UsageCounterRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class SubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);
    private static final String DEFAULT_FREE_PLAN_CODE = "FREE";

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final UsageCounterRepository usageCounterRepository;
    private final PlanService planService;

    public SubscriptionService(SubscriptionRepository subscriptionRepository,
                               PlanRepository planRepository,
                               UsageCounterRepository usageCounterRepository,
                               PlanService planService) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.usageCounterRepository = usageCounterRepository;
        this.planService = planService;
    }

    @Transactional
    public SubscriptionResponse getCurrentSubscription(UUID userId) {
        Instant now = Instant.now();
        Subscription subscription = subscriptionRepository.findCurrentActiveByUserId(userId, now)
                .orElseGet(() -> provisionDefaultFreeSubscription(userId, now));

        Map<String, QuotaInfo> quotas = buildQuotasMap(subscription);
        return SubscriptionResponse.of(subscription, quotas);
    }

    @Transactional
    public Subscription activateSubscription(UUID userId, String planIdOrCode, UUID orderId, Instant paymentTime) {
        if (orderId != null) {
            Optional<Subscription> existingByOrder = subscriptionRepository.findByOrderId(orderId);
            if (existingByOrder.isPresent()) {
                log.info("Subscription already activated for orderId {}. Skipping duplicate activation.", orderId);
                return existingByOrder.get();
            }
        }

        Plan targetPlan = planService.findPlanByIdOrCode(planIdOrCode);
        Instant effectiveStart = paymentTime != null ? paymentTime : Instant.now();
        int durationDays = targetPlan.getDurationDays() != null ? targetPlan.getDurationDays() : 30;

        Instant now = Instant.now();
        Optional<Subscription> currentActiveOpt = subscriptionRepository.findCurrentActiveByUserId(userId, now);

        Subscription subscription;
        if (currentActiveOpt.isPresent()) {
            Subscription current = currentActiveOpt.get();
            if (current.getPlan().getId().equals(targetPlan.getId())) {
                // Gia hạn gói hiện tại: cộng dồn thời hạn
                Instant newExpiresAt = current.getExpiresAt().isAfter(now)
                        ? current.getExpiresAt().plus(durationDays, ChronoUnit.DAYS)
                        : now.plus(durationDays, ChronoUnit.DAYS);
                current.setExpiresAt(newExpiresAt);
                current.setOrderId(orderId);
                subscription = subscriptionRepository.save(current);
                log.info("Extended active subscription {} for user {} until {}",
                        current.getId(), userId, newExpiresAt);
            } else {
                // Nâng cấp gói khác: đóng gói cũ, tạo gói mới
                current.setStatus(SubscriptionStatus.UPGRADED);
                subscriptionRepository.save(current);

                Instant expiresAt = effectiveStart.plus(durationDays, ChronoUnit.DAYS);
                subscription = new Subscription(
                        UUID.randomUUID(),
                        userId,
                        targetPlan,
                        orderId,
                        SubscriptionStatus.ACTIVE,
                        effectiveStart,
                        expiresAt
                );
                subscription = subscriptionRepository.save(subscription);
                log.info("Upgraded subscription for user {} to plan {} (expires: {})",
                        userId, targetPlan.getCode(), expiresAt);
            }
        } else {
            // Đăng ký mới
            Instant expiresAt = effectiveStart.plus(durationDays, ChronoUnit.DAYS);
            subscription = new Subscription(
                    UUID.randomUUID(),
                    userId,
                    targetPlan,
                    orderId,
                    SubscriptionStatus.ACTIVE,
                    effectiveStart,
                    expiresAt
            );
            subscription = subscriptionRepository.save(subscription);
            log.info("Activated new subscription {} for user {} with plan {}",
                    subscription.getId(), userId, targetPlan.getCode());
        }

        return subscription;
    }

    @Transactional
    public UsageConsumeResponse consumeUsage(UUID userId, String featureKey, int requestedQuantity) {
        Instant now = Instant.now();
        Subscription subscription = subscriptionRepository.findCurrentActiveByUserId(userId, now)
                .orElseGet(() -> provisionDefaultFreeSubscription(userId, now));

        Subscription lockedSub = subscriptionRepository.findByIdWithLock(subscription.getId())
                .orElse(subscription);

        Plan plan = planRepository.findByIdWithFeatures(lockedSub.getPlan().getId())
                .orElse(lockedSub.getPlan());

        PlanFeature feature = plan.getFeatures().stream()
                .filter(f -> f.getFeatureKey().equalsIgnoreCase(featureKey))
                .findFirst()
                .orElseThrow(() -> new QuotaExceededException(
                        "Tính năng " + featureKey + " không được hỗ trợ trong gói " + plan.getName(),
                        featureKey, 0, 0
                ));

        String limitVal = feature.getLimitValue();
        if ("false".equalsIgnoreCase(limitVal)) {
            throw new QuotaExceededException(
                    "Gói dịch vụ hiện tại không hỗ trợ tính năng " + featureKey + ". Vui lòng nâng cấp gói.",
                    featureKey, 0, 0
            );
        }

        if ("UNLIMITED".equalsIgnoreCase(limitVal) || "true".equalsIgnoreCase(limitVal)) {
            UsageCounter counter = getOrCreateCounter(lockedSub, featureKey, now);
            counter.increment(requestedQuantity);
            usageCounterRepository.save(counter);
            return new UsageConsumeResponse(true, featureKey, counter.getUsedCount(), -1, -1);
        }

        int limit;
        try {
            limit = Integer.parseInt(limitVal);
        } catch (NumberFormatException e) {
            limit = 0;
        }

        UsageCounter counter = getOrCreateCounter(lockedSub, featureKey, now);
        int currentUsage = counter.getUsedCount() != null ? counter.getUsedCount() : 0;
        if (currentUsage + requestedQuantity > limit) {
            throw new QuotaExceededException(
                    "Bạn đã sử dụng hết hạn mức " + featureKey + " của gói hiện tại (Đã dùng: "
                            + currentUsage + "/" + limit + "). Vui lòng nâng cấp gói.",
                    featureKey, limit, currentUsage
            );
        }

        counter.increment(requestedQuantity);
        usageCounterRepository.save(counter);

        int updatedUsage = counter.getUsedCount();
        int remaining = Math.max(0, limit - updatedUsage);

        log.info("Consumed {} units of {} for user {}. Usage: {}/{}, remaining: {}",
                requestedQuantity, featureKey, userId, updatedUsage, limit, remaining);

        return new UsageConsumeResponse(true, featureKey, updatedUsage, limit, remaining);
    }

    private Subscription provisionDefaultFreeSubscription(UUID userId, Instant now) {
        Plan freePlan = planRepository.findByCodeWithFeatures(DEFAULT_FREE_PLAN_CODE)
                .orElseGet(() -> planRepository.findAllActiveWithFeatures().stream()
                        .filter(p -> p.getPrice().signum() == 0)
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException("Không tìm thấy gói mặc định FREE trong hệ thống")));

        int duration = freePlan.getDurationDays() != null ? freePlan.getDurationDays() : 30;
        Subscription freeSub = new Subscription(
                UUID.randomUUID(),
                userId,
                freePlan,
                null,
                SubscriptionStatus.ACTIVE,
                now,
                now.plus(duration, ChronoUnit.DAYS)
        );
        freeSub = subscriptionRepository.save(freeSub);
        log.info("Auto-provisioned default FREE subscription for user {}", userId);
        return freeSub;
    }

    private Map<String, QuotaInfo> buildQuotasMap(Subscription subscription) {
        Map<String, QuotaInfo> quotas = new LinkedHashMap<>();
        Plan plan = planRepository.findByIdWithFeatures(subscription.getPlan().getId())
                .orElse(subscription.getPlan());

        if (plan.getFeatures() == null) {
            return quotas;
        }

        for (PlanFeature feature : plan.getFeatures()) {
            String key = feature.getFeatureKey();
            String limitVal = feature.getLimitValue();

            if ("UNLIMITED".equalsIgnoreCase(limitVal)) {
                Optional<UsageCounter> counter = usageCounterRepository
                        .findBySubscriptionIdAndFeatureKey(subscription.getId(), key);
                int used = counter.map(UsageCounter::getUsedCount).orElse(0);
                quotas.put(key, new QuotaInfo("UNLIMITED", used, "UNLIMITED"));
            } else if ("true".equalsIgnoreCase(limitVal) || "false".equalsIgnoreCase(limitVal)) {
                boolean enabled = Boolean.parseBoolean(limitVal);
                quotas.put(key, new QuotaInfo(enabled, 0, enabled));
            } else {
                try {
                    int limit = Integer.parseInt(limitVal);
                    Optional<UsageCounter> counter = usageCounterRepository
                            .findBySubscriptionIdAndFeatureKey(subscription.getId(), key);
                    int used = counter.map(UsageCounter::getUsedCount).orElse(0);
                    int remaining = Math.max(0, limit - used);
                    quotas.put(key, new QuotaInfo(limit, used, remaining));
                } catch (NumberFormatException e) {
                    quotas.put(key, new QuotaInfo(limitVal, 0, limitVal));
                }
            }
        }
        return quotas;
    }

    private UsageCounter getOrCreateCounter(Subscription subscription, String featureKey, Instant now) {
        return usageCounterRepository
                .findBySubscriptionIdAndFeatureKeyWithLock(subscription.getId(), featureKey)
                .orElseGet(() -> {
                    UsageCounter newCounter = new UsageCounter(
                            subscription,
                            featureKey,
                            0,
                            subscription.getStartedAt(),
                            subscription.getExpiresAt()
                    );
                    return usageCounterRepository.save(newCounter);
                });
    }
}

