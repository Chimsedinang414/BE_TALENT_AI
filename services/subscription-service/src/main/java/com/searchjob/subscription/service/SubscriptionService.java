package com.searchjob.subscription.service;

import com.searchjob.subscription.dto.response.QuotaInfo;
import com.searchjob.subscription.dto.response.SubscriptionResponse;
import com.searchjob.subscription.dto.response.UsageConsumeResponse;
import com.searchjob.subscription.entity.Plan;
import com.searchjob.subscription.entity.PlanFeature;
import com.searchjob.subscription.entity.ProcessedEvent;
import com.searchjob.subscription.entity.Subscription;
import com.searchjob.subscription.entity.SubscriptionStatus;
import com.searchjob.subscription.entity.UsageCounter;
import com.searchjob.subscription.exception.QuotaExceededException;
import com.searchjob.subscription.repository.PlanRepository;
import com.searchjob.subscription.repository.ProcessedEventRepository;
import com.searchjob.subscription.repository.SubscriptionRepository;
import com.searchjob.subscription.repository.UsageCounterRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages recruiter subscription lifecycle, renewal/upgrade quota rules, and quota consumption.
 *
 * <p>Business rules:
 * <ul>
 *   <li><b>Same-plan renewal while active:</b> extends {@code expiresAt} by {@code +durationDays} and rolls over any
 *       unused numeric feature quota ({@code bonusLimit = remaining}) while resetting {@code usedCount = 0} so the
 *       user receives full quota for the newly purchased cycle plus remaining unused posts.</li>
 *   <li><b>Plan upgrade/switch:</b> marks the previous subscription {@code UPGRADED} and creates a new
 *       {@code ACTIVE} subscription starting at {@code effectiveStart} for {@code durationDays} with fresh quotas.</li>
 * </ul>
 */
@Service
public class SubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);
    private static final String DEFAULT_FREE_PLAN_CODE = "FREE";
    private static final String PAYMENT_COMPLETED_EVENT_TYPE = "payment.completed";

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final UsageCounterRepository usageCounterRepository;
    private final PlanService planService;
    private final ProcessedEventRepository processedEventRepository;

    public SubscriptionService(SubscriptionRepository subscriptionRepository,
                               PlanRepository planRepository,
                               UsageCounterRepository usageCounterRepository,
                               PlanService planService) {
        this(subscriptionRepository, planRepository, usageCounterRepository, planService, null);
    }

    @Autowired
    public SubscriptionService(SubscriptionRepository subscriptionRepository,
                               PlanRepository planRepository,
                               UsageCounterRepository usageCounterRepository,
                               PlanService planService,
                               @Autowired(required = false) ProcessedEventRepository processedEventRepository) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.usageCounterRepository = usageCounterRepository;
        this.planService = planService;
        this.processedEventRepository = processedEventRepository;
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
        String eventKey = buildOrderEventKey(orderId);
        if (eventKey != null && processedEventRepository != null) {
            Optional<ProcessedEvent> alreadyProcessed = processedEventRepository.findById(eventKey);
            if (alreadyProcessed.isPresent()) {
                log.info("Event {} already processed (orderId={}). Skipping duplicate activation.", eventKey, orderId);
                return resolveExistingSubscription(alreadyProcessed.get(), orderId, userId);
            }
        }
        if (orderId != null) {
            Optional<Subscription> existingByOrder = subscriptionRepository.findByOrderId(orderId);
            if (existingByOrder.isPresent()) {
                log.info("Subscription already activated for orderId {}. Skipping duplicate activation.", orderId);
                recordProcessedEventIfAbsent(eventKey, orderId, existingByOrder.get().getId());
                return existingByOrder.get();
            }
        }

        Plan targetPlan = planService.findPlanByIdOrCode(planIdOrCode);
        Instant effectiveStart = paymentTime != null ? paymentTime : Instant.now();
        int durationDays = targetPlan.getDurationDays() != null ? targetPlan.getDurationDays() : 30;

        Instant now = Instant.now();
        Optional<Subscription> currentActiveOpt = subscriptionRepository.findCurrentActiveByUserIdWithLock(userId, now);

        Subscription subscription;
        if (currentActiveOpt.isPresent()) {
            Subscription current = currentActiveOpt.get();
            if (current.getPlan().getId().equals(targetPlan.getId())) {
                Instant newExpiresAt = current.getExpiresAt().isAfter(now)
                        ? current.getExpiresAt().plus(durationDays, ChronoUnit.DAYS)
                        : now.plus(durationDays, ChronoUnit.DAYS);
                current.setExpiresAt(newExpiresAt);
                current.setOrderId(orderId);
                subscription = subscriptionRepository.save(current);
                rollOverQuotasForRenewal(subscription, targetPlan, now, newExpiresAt);
                log.info("Extended active subscription {} for user {} until {} with refreshed cycle quotas",
                        current.getId(), userId, newExpiresAt);
            } else {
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

        if (eventKey != null && processedEventRepository != null) {
            try {
                processedEventRepository.saveAndFlush(new ProcessedEvent(
                        eventKey, PAYMENT_COMPLETED_EVENT_TYPE, orderId, subscription.getId()));
            } catch (DataIntegrityViolationException ex) {
                throw new IllegalStateException("Concurrent duplicate activation detected for order " + orderId, ex);
            }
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

        int baseLimit = parseIntOrZero(limitVal);
        UsageCounter counter = getOrCreateCounter(lockedSub, featureKey, now);
        int effectiveLimit = baseLimit + counter.getBonusLimit();
        int currentUsage = counter.getUsedCount() != null ? counter.getUsedCount() : 0;
        if (currentUsage + requestedQuantity > effectiveLimit) {
            throw new QuotaExceededException(
                    "Bạn đã sử dụng hết hạn mức " + featureKey + " của gói hiện tại (Đã dùng: "
                            + currentUsage + "/" + effectiveLimit + "). Vui lòng nâng cấp gói.",
                    featureKey, effectiveLimit, currentUsage
            );
        }

        counter.increment(requestedQuantity);
        usageCounterRepository.save(counter);

        int updatedUsage = counter.getUsedCount();
        int remaining = Math.max(0, effectiveLimit - updatedUsage);

        log.info("Consumed {} units of {} for user {}. Usage: {}/{}, remaining: {}",
                requestedQuantity, featureKey, userId, updatedUsage, effectiveLimit, remaining);

        return new UsageConsumeResponse(true, featureKey, updatedUsage, effectiveLimit, remaining);
    }

    private void rollOverQuotasForRenewal(Subscription subscription, Plan targetPlan, Instant now, Instant newExpiresAt) {
        List<UsageCounter> existingCounters = usageCounterRepository.findBySubscriptionId(subscription.getId());
        if (existingCounters == null || existingCounters.isEmpty()) {
            return;
        }

        Plan fullPlan = planRepository.findByIdWithFeatures(targetPlan.getId()).orElse(targetPlan);
        Map<String, String> featureLimits = new LinkedHashMap<>();
        if (fullPlan.getFeatures() != null) {
            for (PlanFeature f : fullPlan.getFeatures()) {
                featureLimits.put(f.getFeatureKey().toUpperCase(java.util.Locale.ROOT), f.getLimitValue());
            }
        }

        for (UsageCounter counter : existingCounters) {
            UsageCounter lockedCounter = usageCounterRepository
                    .findBySubscriptionIdAndFeatureKeyWithLock(subscription.getId(), counter.getFeatureKey())
                    .orElse(counter);
            String limitVal = featureLimits.get(lockedCounter.getFeatureKey().toUpperCase(java.util.Locale.ROOT));
            int carriedOver = 0;
            if (limitVal != null
                    && !"UNLIMITED".equalsIgnoreCase(limitVal)
                    && !"true".equalsIgnoreCase(limitVal)
                    && !"false".equalsIgnoreCase(limitVal)) {
                int baseLimit = parseIntOrZero(limitVal);
                int currentEffectiveLimit = baseLimit + lockedCounter.getBonusLimit();
                int used = lockedCounter.getUsedCount() != null ? lockedCounter.getUsedCount() : 0;
                carriedOver = Math.max(0, currentEffectiveLimit - used);
            }
            Instant safePeriodStart = !now.equals(lockedCounter.getPeriodStart()) ? now : now.plusNanos(1);
            lockedCounter.resetForRenewal(carriedOver, safePeriodStart, newExpiresAt);
            usageCounterRepository.save(lockedCounter);
        }
    }

    private Subscription resolveExistingSubscription(ProcessedEvent processedEvent, UUID orderId, UUID userId) {
        if (processedEvent.getSubscriptionId() != null) {
            Optional<Subscription> byId = subscriptionRepository.findById(processedEvent.getSubscriptionId());
            if (byId.isPresent()) {
                return byId.get();
            }
        }
        return subscriptionRepository.findByOrderId(orderId)
                .or(() -> subscriptionRepository.findCurrentActiveByUserId(userId, Instant.now()))
                .orElse(null);
    }

    private void recordProcessedEventIfAbsent(String eventKey, UUID orderId, UUID subscriptionId) {
        if (eventKey != null && processedEventRepository != null && !processedEventRepository.existsById(eventKey)) {
            processedEventRepository.save(new ProcessedEvent(
                    eventKey, PAYMENT_COMPLETED_EVENT_TYPE, orderId, subscriptionId));
        }
    }

    private static String buildOrderEventKey(UUID orderId) {
        return orderId != null ? PAYMENT_COMPLETED_EVENT_TYPE + ":order:" + orderId : null;
    }

    private static int parseIntOrZero(String limitVal) {
        try {
            return Integer.parseInt(limitVal);
        } catch (NumberFormatException e) {
            return 0;
        }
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
                    int baseLimit = Integer.parseInt(limitVal);
                    Optional<UsageCounter> counter = usageCounterRepository
                            .findBySubscriptionIdAndFeatureKey(subscription.getId(), key);
                    int bonus = counter.map(UsageCounter::getBonusLimit).orElse(0);
                    int effectiveLimit = baseLimit + bonus;
                    int used = counter.map(UsageCounter::getUsedCount).orElse(0);
                    int remaining = Math.max(0, effectiveLimit - used);
                    quotas.put(key, new QuotaInfo(effectiveLimit, used, remaining));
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
                            subscription.getStartedAt() != null ? subscription.getStartedAt() : now,
                            subscription.getExpiresAt()
                    );
                    return usageCounterRepository.save(newCounter);
                });
    }
}
