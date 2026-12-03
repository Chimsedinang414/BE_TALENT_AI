package com.searchjob.subscription.application.service;

import com.searchjob.subscription.domain.model.SubscriptionView;
import com.searchjob.subscription.application.port.in.SubscriptionUseCase;
import com.searchjob.subscription.application.port.out.PlanRepositoryPort;
import com.searchjob.subscription.application.port.out.ProcessedEventRepositoryPort;
import com.searchjob.subscription.application.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.application.port.out.SubscriptionLifecycleOutboxPort;
import com.searchjob.subscription.application.port.out.TransactionPort;
import com.searchjob.subscription.application.port.out.UsageCounterRepositoryPort;
import com.searchjob.subscription.domain.exception.PlanNotFoundException;
import com.searchjob.subscription.domain.model.Plan;
import com.searchjob.subscription.domain.model.PlanFeature;
import com.searchjob.subscription.domain.model.ProcessedEvent;
import com.searchjob.subscription.domain.model.Subscription;
import com.searchjob.subscription.domain.model.SubscriptionStatus;
import com.searchjob.subscription.domain.model.UsageCounter;
import com.searchjob.subscription.domain.model.SubscriptionActivated;
import com.searchjob.subscription.domain.model.SubscriptionExpired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Application service: subscription lifecycle (activate, expire, auto-provision).
 * No Spring annotations — wired by {@link com.searchjob.subscription.config.SubscriptionUseCaseConfig}.
 *
 * <p>Bug fixes applied:
 * <ul>
 *   <li>[M-01] Race condition on first-time provisioning is handled by catching
 *       DataIntegrityViolationException at the adapter layer; here we rely on the unique index
 *       {@code uq_subscription_active_per_user} (Flyway V5).</li>
 * </ul>
 */
public class SubscriptionApplicationService implements SubscriptionUseCase {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionApplicationService.class);
    private static final String DEFAULT_FREE_PLAN_CODE = "FREE";
    private static final String PAYMENT_COMPLETED_EVENT_TYPE = "payment.completed";

    private final SubscriptionRepositoryPort subscriptionRepository;
    private final PlanRepositoryPort planRepository;
    private final UsageCounterRepositoryPort usageCounterRepository;
    private final ProcessedEventRepositoryPort processedEventRepository;
    private final SubscriptionLifecycleOutboxPort lifecycleOutbox;
    private final TransactionPort transactionPort;

    public SubscriptionApplicationService(
            SubscriptionRepositoryPort subscriptionRepository,
            PlanRepositoryPort planRepository,
            UsageCounterRepositoryPort usageCounterRepository,
            ProcessedEventRepositoryPort processedEventRepository) {
        this(subscriptionRepository, planRepository, usageCounterRepository,
                processedEventRepository, null, TransactionPort.direct());
    }

    public SubscriptionApplicationService(
            SubscriptionRepositoryPort subscriptionRepository,
            PlanRepositoryPort planRepository,
            UsageCounterRepositoryPort usageCounterRepository,
            ProcessedEventRepositoryPort processedEventRepository,
            SubscriptionLifecycleOutboxPort lifecycleOutbox) {
        this(subscriptionRepository, planRepository, usageCounterRepository,
                processedEventRepository, lifecycleOutbox, TransactionPort.direct());
    }

    public SubscriptionApplicationService(
            SubscriptionRepositoryPort subscriptionRepository,
            PlanRepositoryPort planRepository,
            UsageCounterRepositoryPort usageCounterRepository,
            ProcessedEventRepositoryPort processedEventRepository,
            SubscriptionLifecycleOutboxPort lifecycleOutbox,
            TransactionPort transactionPort) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.usageCounterRepository = usageCounterRepository;
        this.processedEventRepository = processedEventRepository;
        this.lifecycleOutbox = lifecycleOutbox;
        this.transactionPort = transactionPort != null ? transactionPort : TransactionPort.direct();
    }

    // ── Public use cases ────────────────────────────────────────────────────

    @Override
    public SubscriptionView getCurrentSubscription(UUID userId) {
        Instant now = Instant.now();
        Optional<Subscription> existing = transactionPort.inReadOnlyTransaction(() ->
                subscriptionRepository.findCurrentActiveByUserId(userId, now));
        Subscription subscription = existing.orElseGet(() -> provisionDefaultFreeSubscription(userId, now));
        return transactionPort.inReadOnlyTransaction(() -> toView(subscription));
    }

    @Override
    public void activateSubscription(UUID userId, String userEmail, String planIdOrCode,
                                     UUID orderId, Instant paymentTime) {
        transactionPort.inTransaction(() -> activateSubscriptionInTransaction(
                userId, userEmail, planIdOrCode, orderId, paymentTime));
    }

    private void activateSubscriptionInTransaction(UUID userId, String userEmail, String planIdOrCode,
                                                   UUID orderId, Instant paymentTime) {
        String eventKey = buildOrderEventKey(orderId);

        // Idempotency guard: skip if this payment was already processed
        if (eventKey != null && processedEventRepository.existsByEventKey(eventKey)) {
            log.info("Event {} already processed (orderId={}). Skipping duplicate activation.", eventKey, orderId);
            return;
        }
        if (orderId != null) {
            Optional<Subscription> existingByOrder = subscriptionRepository.findByOrderId(orderId);
            if (existingByOrder.isPresent()) {
                log.info("Order {} already linked to a subscription. Skipping duplicate activation.", orderId);
                recordProcessedEventIfAbsent(eventKey, orderId, existingByOrder.get().getId());
                return;
            }
        }

        Plan plan = resolvePlan(planIdOrCode);
        Instant now = Instant.now();
        Instant effectiveStart = paymentTime != null ? paymentTime : now;
        int duration = plan.durationDays() != null ? plan.durationDays() : 30;

        // Clear any overdue ACTIVE subscription rows before checking/inserting so uq_subscription_active_per_user holds.
        subscriptionRepository.expireOverdueByUserId(userId, now);

        // Lock active subscription row (FOR UPDATE) to serialize concurrent activations and quota mutations.
        Optional<Subscription> existingOpt = subscriptionRepository.findCurrentActiveByUserIdWithLock(userId, now);

        // Re-check idempotency after acquiring row lock in case a duplicate event committed while we waited.
        if (eventKey != null && processedEventRepository.existsByEventKey(eventKey)) {
            log.info("Event {} already processed while awaiting lock (orderId={}). Skipping.", eventKey, orderId);
            return;
        }

        Subscription result;
        if (existingOpt.isPresent()) {
            Subscription existing = existingOpt.get();
            if (existing.getPlan().id().equals(plan.id())) {
                result = handleRenewal(existing, plan, duration, effectiveStart, now);
            } else {
                result = handleUpgrade(existing, plan, duration, effectiveStart, orderId);
            }
        } else {
            result = createNewSubscription(userId, plan, orderId, effectiveStart, duration);
        }

        recordProcessedEventIfAbsent(eventKey, orderId, result.getId());
        enqueueActivatedEvent(result, plan, userEmail, orderId, effectiveStart);
        log.info("Subscription activated: userId={}, plan={}, subscriptionId={}", userId, plan.code(), result.getId());
    }

    @Override
    public int expireOverdueSubscriptions() {
        return transactionPort.inTransaction(this::expireOverdueSubscriptionsInTransaction);
    }

    private int expireOverdueSubscriptionsInTransaction() {
        Instant now = Instant.now();
        List<Subscription> expired = subscriptionRepository.findExpired(now);
        if (expired.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (Subscription subscription : expired) {
            int updated = subscriptionRepository.bulkUpdateStatus(
                    List.of(subscription.getId()), SubscriptionStatus.EXPIRED);
            if (updated == 0) {
                continue;
            }
            count += updated;
            enqueueExpiredEvent(subscription, now);
        }
        log.info("Expired {} overdue subscriptions.", count);
        return count;
    }

    private void enqueueExpiredEvent(Subscription subscription, Instant timestamp) {
        if (lifecycleOutbox == null) {
            return;
        }
        lifecycleOutbox.enqueueExpired(new SubscriptionExpired(
                UUID.randomUUID(),
                timestamp,
                subscription.getId(),
                subscription.getUserId(),
                subscription.getPlan().name(),
                subscription.getExpiresAt()));
    }

    // ── Internal helpers ─────────────────────────────────────────────────────

    private Subscription provisionDefaultFreeSubscription(UUID userId, Instant now) {
        try {
            return transactionPort.inNewTransaction(() -> {
                Optional<Subscription> existing = subscriptionRepository.findCurrentActiveByUserId(userId, now);
                if (existing.isPresent()) {
                    return existing.get();
                }
                subscriptionRepository.expireOverdueByUserId(userId, now);

                Plan freePlan = planRepository.findByCodeWithFeatures(DEFAULT_FREE_PLAN_CODE)
                        .orElseGet(() -> planRepository.findAllActiveWithFeatures().stream()
                                .filter(p -> p.price().signum() == 0)
                                .findFirst()
                                .orElseThrow(() -> new IllegalStateException(
                                        "Không tìm thấy gói mặc định FREE trong hệ thống")));

                int duration = freePlan.durationDays() != null ? freePlan.durationDays() : 30;
                Subscription freeSub = new Subscription(
                        UUID.randomUUID(), userId, freePlan, null,
                        SubscriptionStatus.ACTIVE, now, now.plus(duration, ChronoUnit.DAYS));
                Subscription saved = subscriptionRepository.save(freeSub);
                log.info("Auto-provisioned default FREE subscription for user {}", userId);
                return saved;
            });
        } catch (RuntimeException e) {
            // [M-01] Concurrent provisioning may hit uq_subscription_active_per_user;
            // REQUIRES_NEW rolled back cleanly, so re-read the winner's row in a fresh transaction.
            log.warn("Concurrent free subscription provisioning fallback for user {}: {}", userId, e.getMessage());
            return transactionPort.inReadOnlyTransaction(() ->
                    subscriptionRepository.findCurrentActiveByUserId(userId, now))
                    .orElseThrow(() -> e);
        }
    }

    private Subscription handleRenewal(Subscription existing, Plan plan, int duration,
                                       Instant effectiveStart, Instant now) {
        Instant baseExpiry = existing.getExpiresAt().isAfter(now) ? existing.getExpiresAt() : now;
        Instant newExpiry = baseExpiry.plus(duration, ChronoUnit.DAYS);
        existing.setExpiresAt(newExpiry);

        // Roll over unused numeric quotas as bonus under row lock
        for (PlanFeature feature : plan.features()) {
            rollOverBonus(existing, feature, effectiveStart, newExpiry);
        }
        return subscriptionRepository.save(existing);
    }

    private void rollOverBonus(Subscription sub, PlanFeature feature, Instant newStart, Instant newEnd) {
        try {
            int baseLimit = Integer.parseInt(feature.limitValue());
            usageCounterRepository.findBySubscriptionIdAndFeatureKeyWithLock(sub.getId(), feature.featureKey())
                    .ifPresent(counter -> {
                        int remaining = Math.max(0, baseLimit + counter.getBonusLimit() - counter.getUsedCount());
                        counter.resetForRenewal(remaining, newStart, newEnd);
                        usageCounterRepository.save(counter);
                    });
        } catch (NumberFormatException ignored) {
            // boolean / UNLIMITED features have no bonus rollover
        }
    }

    private Subscription handleUpgrade(Subscription old, Plan newPlan, int duration,
                                        Instant effectiveStart, UUID orderId) {
        old.setStatus(SubscriptionStatus.UPGRADED);
        subscriptionRepository.save(old);
        return createNewSubscription(old.getUserId(), newPlan, orderId, effectiveStart, duration);
    }

    private Subscription createNewSubscription(UUID userId, Plan plan, UUID orderId,
                                                Instant start, int duration) {
        Subscription sub = new Subscription(
                UUID.randomUUID(), userId, plan, orderId,
                SubscriptionStatus.ACTIVE, start, start.plus(duration, ChronoUnit.DAYS));
        return subscriptionRepository.save(sub);
    }

    private Plan resolvePlan(String planIdOrCode) {
        try {
            UUID id = UUID.fromString(planIdOrCode);
            return planRepository.findByIdWithFeatures(id)
                    .orElseGet(() -> planRepository.findByCodeWithFeatures(planIdOrCode)
                            .orElseThrow(() -> new PlanNotFoundException(
                                    "Không tìm thấy gói: " + planIdOrCode)));
        } catch (IllegalArgumentException e) {
            return planRepository.findByCodeWithFeatures(planIdOrCode)
                    .orElseThrow(() -> new PlanNotFoundException(
                            "Không tìm thấy gói: " + planIdOrCode));
        }
    }

    private SubscriptionView toView(Subscription sub) {
        Plan plan = planRepository.findByIdWithFeatures(sub.getPlan().id())
                .orElse(sub.getPlan());
        Map<String, SubscriptionView.QuotaDetail> quotas = buildQuotas(sub, plan);
        return new SubscriptionView(
                sub.getId(), sub.getUserId(),
                plan.code(), plan.name(),
                sub.getStatus(),
                sub.getStartedAt(), sub.getExpiresAt(), quotas);
    }

    private Map<String, SubscriptionView.QuotaDetail> buildQuotas(Subscription sub, Plan plan) {
        Map<String, SubscriptionView.QuotaDetail> quotas = new LinkedHashMap<>();

        for (PlanFeature feature : plan.features()) {
            String key = feature.featureKey();
            String limitVal = feature.limitValue();

            if ("UNLIMITED".equalsIgnoreCase(limitVal)) {
                int used = usageCounterRepository.findBySubscriptionIdAndFeatureKey(sub.getId(), key)
                        .map(UsageCounter::getUsedCount).orElse(0);
                quotas.put(key, new SubscriptionView.QuotaDetail("UNLIMITED", used, "UNLIMITED"));
            } else if ("true".equalsIgnoreCase(limitVal) || "false".equalsIgnoreCase(limitVal)) {
                boolean enabled = Boolean.parseBoolean(limitVal);
                quotas.put(key, new SubscriptionView.QuotaDetail(enabled, 0, enabled));
            } else {
                try {
                    int baseLimit = Integer.parseInt(limitVal);
                    Optional<UsageCounter> counter = usageCounterRepository
                            .findBySubscriptionIdAndFeatureKey(sub.getId(), key);
                    int bonus = counter.map(UsageCounter::getBonusLimit).orElse(0);
                    int effectiveLimit = baseLimit + bonus;
                    int used = counter.map(UsageCounter::getUsedCount).orElse(0);
                    int remaining = Math.max(0, effectiveLimit - used);
                    quotas.put(key, new SubscriptionView.QuotaDetail(effectiveLimit, used, remaining));
                } catch (NumberFormatException e) {
                    quotas.put(key, new SubscriptionView.QuotaDetail(limitVal, 0, limitVal));
                }
            }
        }
        return quotas;
    }

    private static String buildOrderEventKey(UUID orderId) {
        return orderId != null ? PAYMENT_COMPLETED_EVENT_TYPE + ":order:" + orderId : null;
    }

    private void recordProcessedEventIfAbsent(String eventKey, UUID orderId, UUID subscriptionId) {
        if (eventKey != null && !processedEventRepository.existsByEventKey(eventKey)) {
            processedEventRepository.save(
                    new ProcessedEvent(eventKey, PAYMENT_COMPLETED_EVENT_TYPE, orderId, subscriptionId));
        }
    }

    private void enqueueActivatedEvent(Subscription subscription, Plan plan, String userEmail,
                                       UUID orderId, Instant effectiveStart) {
        if (lifecycleOutbox == null) {
            return;
        }
        lifecycleOutbox.enqueueActivated(new SubscriptionActivated(
                UUID.randomUUID(),
                Instant.now(),
                subscription.getId(),
                orderId,
                subscription.getUserId(),
                userEmail,
                plan.code(),
                plan.name(),
                plan.price(),
                plan.currency(),
                effectiveStart,
                subscription.getExpiresAt()
        ));
    }
}
