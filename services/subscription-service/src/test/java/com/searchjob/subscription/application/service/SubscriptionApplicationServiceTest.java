package com.searchjob.subscription.application.service;

import com.searchjob.subscription.domain.model.SubscriptionStatus;
import com.searchjob.subscription.domain.model.SubscriptionView;
import com.searchjob.subscription.domain.port.out.PlanRepositoryPort;
import com.searchjob.subscription.domain.port.out.ProcessedEventRepositoryPort;
import com.searchjob.subscription.domain.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.domain.port.out.UsageCounterRepositoryPort;
import com.searchjob.subscription.entity.Plan;
import com.searchjob.subscription.entity.PlanFeature;
import com.searchjob.subscription.entity.ProcessedEvent;
import com.searchjob.subscription.entity.Subscription;
import com.searchjob.subscription.entity.UsageCounter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionApplicationServiceTest {

    private FakeSubscriptionRepositoryPort subscriptionRepo;
    private FakePlanRepositoryPort planRepo;
    private FakeUsageCounterRepositoryPort usageRepo;
    private FakeProcessedEventRepositoryPort processedEventRepo;
    private SubscriptionApplicationService service;

    private Plan freePlan;
    private Plan basicPlan;

    @BeforeEach
    void setUp() {
        subscriptionRepo = new FakeSubscriptionRepositoryPort();
        planRepo = new FakePlanRepositoryPort();
        usageRepo = new FakeUsageCounterRepositoryPort();
        processedEventRepo = new FakeProcessedEventRepositoryPort();

        service = new SubscriptionApplicationService(
                subscriptionRepo, planRepo, usageRepo, processedEventRepo);

        freePlan = new Plan(UUID.randomUUID(), "FREE", "Free Plan", "Free",
                BigDecimal.ZERO, "VND", 30, true);
        freePlan.addFeature(new PlanFeature(freePlan, "JOB_POST_LIMIT", "2"));
        planRepo.plans.put("FREE", freePlan);

        basicPlan = new Plan(UUID.randomUUID(), "BASIC", "Basic Plan", "Basic",
                BigDecimal.valueOf(499000), "VND", 30, true);
        basicPlan.addFeature(new PlanFeature(basicPlan, "JOB_POST_LIMIT", "10"));
        planRepo.plans.put("BASIC", basicPlan);
    }

    @Test
    @DisplayName("getCurrentSubscription auto-provisions FREE plan when user has no active subscription")
    void should_auto_provision_free_when_none_active() {
        UUID userId = UUID.randomUUID();
        SubscriptionView view = service.getCurrentSubscription(userId);

        assertThat(view).isNotNull();
        assertThat(view.planCode()).isEqualTo("FREE");
        assertThat(view.status()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(subscriptionRepo.savedSubscriptions).hasSize(1);
    }

    @Test
    @DisplayName("activateSubscription skips duplicate activation if order already processed")
    void should_skip_duplicate_order_activation() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        String eventKey = "payment.completed:order:" + orderId;
        processedEventRepo.events.put(eventKey, new ProcessedEvent(eventKey, "payment.completed", orderId, null));

        service.activateSubscription(userId, "BASIC", orderId, Instant.now());

        assertThat(subscriptionRepo.savedSubscriptions).isEmpty();
    }

    @Test
    @DisplayName("activateSubscription creates new subscription and saves idempotency event")
    void should_create_subscription_when_new() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        String eventKey = "payment.completed:order:" + orderId;

        service.activateSubscription(userId, "BASIC", orderId, Instant.now());

        assertThat(subscriptionRepo.savedSubscriptions).hasSize(1);
        assertThat(processedEventRepo.events).containsKey(eventKey);
    }

    @Test
    @DisplayName("expireOverdueSubscriptions bulk-updates expired subscriptions to EXPIRED")
    void should_bulk_expire_overdue() {
        Subscription s1 = new Subscription(UUID.randomUUID(), UUID.randomUUID(), freePlan, null,
                com.searchjob.subscription.entity.SubscriptionStatus.ACTIVE,
                Instant.now().minus(40, ChronoUnit.DAYS), Instant.now().minus(10, ChronoUnit.DAYS));
        subscriptionRepo.expiredList.add(s1);

        int count = service.expireOverdueSubscriptions();

        assertThat(count).isEqualTo(1);
        assertThat(subscriptionRepo.lastBulkUpdatedIds).contains(s1.getId());
    }

    // --- Fakes ---
    static class FakeSubscriptionRepositoryPort implements SubscriptionRepositoryPort {
        List<Subscription> savedSubscriptions = new ArrayList<>();
        List<Subscription> expiredList = new ArrayList<>();
        List<UUID> lastBulkUpdatedIds = new ArrayList<>();

        @Override public Optional<Subscription> findCurrentActiveByUserId(UUID userId, Instant asOf) {
            return savedSubscriptions.stream().filter(s -> s.getUserId().equals(userId)).findFirst();
        }
        @Override public Optional<Subscription> findByOrderId(UUID orderId) { return Optional.empty(); }
        @Override public Optional<Subscription> findById(UUID id) { return Optional.empty(); }
        @Override public List<Subscription> findExpired(Instant asOf) { return expiredList; }
        @Override public Subscription save(Subscription subscription) {
            if (subscription.getId() == null) subscription.setId(UUID.randomUUID());
            savedSubscriptions.add(subscription);
            return subscription;
        }
        @Override public int bulkUpdateStatus(List<UUID> ids, com.searchjob.subscription.entity.SubscriptionStatus newStatus) {
            lastBulkUpdatedIds.addAll(ids);
            return ids.size();
        }
    }

    static class FakePlanRepositoryPort implements PlanRepositoryPort {
        Map<String, Plan> plans = new HashMap<>();
        @Override public Optional<Plan> findByIdWithFeatures(UUID id) {
            return plans.values().stream().filter(p -> p.getId().equals(id)).findFirst();
        }
        @Override public Optional<Plan> findByCodeWithFeatures(String code) {
            return Optional.ofNullable(plans.get(code));
        }
        @Override public List<Plan> findAllActiveWithFeatures() {
            return new ArrayList<>(plans.values());
        }
    }

    static class FakeUsageCounterRepositoryPort implements UsageCounterRepositoryPort {
        Map<String, UsageCounter> counters = new HashMap<>();
        @Override public Optional<UsageCounter> findBySubscriptionIdAndFeatureKeyWithLock(UUID sId, String fKey) {
            return Optional.ofNullable(counters.get(sId + ":" + fKey));
        }
        @Override public Optional<UsageCounter> findBySubscriptionIdAndFeatureKey(UUID sId, String fKey) {
            return Optional.ofNullable(counters.get(sId + ":" + fKey));
        }
        @Override public UsageCounter save(UsageCounter counter) {
            counters.put(counter.getSubscription().getId() + ":" + counter.getFeatureKey(), counter);
            return counter;
        }
    }

    static class FakeProcessedEventRepositoryPort implements ProcessedEventRepositoryPort {
        Map<String, ProcessedEvent> events = new HashMap<>();
        @Override public boolean existsByEventKey(String eventKey) { return events.containsKey(eventKey); }
        @Override public Optional<ProcessedEvent> findByEventKey(String eventKey) { return Optional.ofNullable(events.get(eventKey)); }
        @Override public ProcessedEvent save(ProcessedEvent event) { events.put(event.getEventKey(), event); return event; }
    }
}
