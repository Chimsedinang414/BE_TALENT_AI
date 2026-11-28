package com.searchjob.subscription.service;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.query.FluentQuery;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SubscriptionServiceTest {

    private FakePlanRepository planRepository;
    private FakeSubscriptionRepository subscriptionRepository;
    private FakeUsageCounterRepository usageCounterRepository;
    private FakeProcessedEventRepository processedEventRepository;
    private PlanService planService;
    private SubscriptionService subscriptionService;

    private Plan freePlan;
    private Plan basicPlan;
    private Plan proPlan;

    @BeforeEach
    void setUp() {
        planRepository = new FakePlanRepository();
        subscriptionRepository = new FakeSubscriptionRepository();
        usageCounterRepository = new FakeUsageCounterRepository();
        processedEventRepository = new FakeProcessedEventRepository();
        planService = new PlanService(planRepository);
        subscriptionService = new SubscriptionService(
                subscriptionRepository,
                planRepository,
                usageCounterRepository,
                planService,
                processedEventRepository
        );

        freePlan = new Plan(
                UUID.fromString("11111111-0000-0000-0000-000000000001"),
                "FREE",
                "Gói Khởi Động",
                "Free",
                BigDecimal.ZERO,
                "VND",
                30,
                true
        );
        freePlan.addFeature(new PlanFeature(freePlan, "MAX_POSTS", "2"));
        freePlan.addFeature(new PlanFeature(freePlan, "AI_MATCHING", "false"));
        planRepository.save(freePlan);

        basicPlan = new Plan(
                UUID.fromString("4a7f01c8-8924-42b7-a38f-9a489d81d290"),
                "BASIC",
                "Gói Tiêu Chuẩn",
                "Basic",
                BigDecimal.valueOf(499000),
                "VND",
                30,
                true
        );
        basicPlan.addFeature(new PlanFeature(basicPlan, "MAX_POSTS", "10"));
        basicPlan.addFeature(new PlanFeature(basicPlan, "AI_MATCHING", "true"));
        basicPlan.addFeature(new PlanFeature(basicPlan, "CV_SEARCH_LIMIT", "50"));
        planRepository.save(basicPlan);

        proPlan = new Plan(
                UUID.fromString("7b8c9d0e-1f2a-3b4c-5d6e-7f8a9b0c1d2e"),
                "PRO",
                "Gói Nâng Cao",
                "Pro",
                BigDecimal.valueOf(1499000),
                "VND",
                30,
                true
        );
        proPlan.addFeature(new PlanFeature(proPlan, "MAX_POSTS", "UNLIMITED"));
        proPlan.addFeature(new PlanFeature(proPlan, "AI_MATCHING", "true"));
        planRepository.save(proPlan);
    }

    @Test
    @DisplayName("should auto-provision FREE subscription when new user requests subscription info")
    void should_auto_provision_free_plan_when_new_user() {
        UUID userId = UUID.randomUUID();

        SubscriptionResponse response = subscriptionService.getCurrentSubscription(userId);

        assertThat(response).isNotNull();
        assertThat(response.plan().code()).isEqualTo("FREE");
        assertThat(response.status()).isEqualTo("ACTIVE");
        assertThat(response.quotas()).containsKey("MAX_POSTS");
        assertThat(response.quotas().get("MAX_POSTS").limit()).isEqualTo(2);
        assertThat(response.quotas().get("MAX_POSTS").used()).isEqualTo(0);
        assertThat(response.quotas().get("MAX_POSTS").remaining()).isEqualTo(2);
        assertThat(subscriptionRepository.store).hasSize(1);
    }

    @Test
    @DisplayName("should activate subscription on payment event")
    void should_activate_subscription_on_payment_event() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        Subscription sub = subscriptionService.activateSubscription(
                userId, basicPlan.getId().toString(), orderId, Instant.now());

        assertThat(sub).isNotNull();
        assertThat(sub.getPlan().getCode()).isEqualTo("BASIC");
        assertThat(sub.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(sub.getOrderId()).isEqualTo(orderId);
    }

    @Test
    @DisplayName("should extend expiration when same plan is renewed")
    void should_extend_subscription_when_same_plan_renewed() {
        UUID userId = UUID.randomUUID();
        UUID firstOrderId = UUID.randomUUID();
        UUID secondOrderId = UUID.randomUUID();
        Instant now = Instant.now();

        Subscription firstSub = subscriptionService.activateSubscription(
                userId, "BASIC", firstOrderId, now);
        Instant firstExpiresAt = firstSub.getExpiresAt();

        Subscription secondSub = subscriptionService.activateSubscription(
                userId, "BASIC", secondOrderId, now);

        assertThat(secondSub.getId()).isEqualTo(firstSub.getId());
        assertThat(secondSub.getExpiresAt()).isAfter(firstExpiresAt);
        assertThat(ChronoUnit.DAYS.between(firstExpiresAt, secondSub.getExpiresAt())).isEqualTo(30);
    }

    @Test
    @DisplayName("should upgrade plan and mark old plan as UPGRADED")
    void should_upgrade_subscription_when_different_plan_purchased() {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();

        Subscription basicSub = subscriptionService.activateSubscription(
                userId, "BASIC", UUID.randomUUID(), now);
        assertThat(basicSub.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);

        Subscription proSub = subscriptionService.activateSubscription(
                userId, "PRO", UUID.randomUUID(), now);

        assertThat(proSub.getPlan().getCode()).isEqualTo("PRO");
        assertThat(proSub.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(basicSub.getStatus()).isEqualTo(SubscriptionStatus.UPGRADED);
    }

    @Test
    @DisplayName("should consume quota successfully when within limit")
    void should_consume_quota_successfully_when_within_limit() {
        UUID userId = UUID.randomUUID();
        subscriptionService.activateSubscription(userId, "BASIC", UUID.randomUUID(), Instant.now());

        UsageConsumeResponse response = subscriptionService.consumeUsage(userId, "MAX_POSTS", 1);

        assertThat(response.allowed()).isTrue();
        assertThat(response.currentUsage()).isEqualTo(1);
        assertThat(response.limit()).isEqualTo(10);
        assertThat(response.remaining()).isEqualTo(9);

        // Consume another 2
        UsageConsumeResponse second = subscriptionService.consumeUsage(userId, "MAX_POSTS", 2);
        assertThat(second.currentUsage()).isEqualTo(3);
        assertThat(second.remaining()).isEqualTo(7);
    }

    @Test
    @DisplayName("should throw QuotaExceededException when usage exceeds limit")
    void should_throw_quota_exceeded_when_limit_reached() {
        UUID userId = UUID.randomUUID();
        // User gets FREE tier (limit = 2 posts)
        subscriptionService.consumeUsage(userId, "MAX_POSTS", 2);

        // Attempt to post 3rd job
        assertThatThrownBy(() -> subscriptionService.consumeUsage(userId, "MAX_POSTS", 1))
                .isInstanceOf(QuotaExceededException.class)
                .hasMessageContaining("Bạn đã sử dụng hết hạn mức");
    }

    @Test
    @DisplayName("should allow UNLIMITED usage for Pro plan")
    void should_allow_unlimited_usage_for_pro_plan() {
        UUID userId = UUID.randomUUID();
        subscriptionService.activateSubscription(userId, "PRO", UUID.randomUUID(), Instant.now());

        UsageConsumeResponse response = subscriptionService.consumeUsage(userId, "MAX_POSTS", 100);

        assertThat(response.allowed()).isTrue();
        assertThat(response.limit()).isEqualTo(-1);
        assertThat(response.remaining()).isEqualTo(-1);
        assertThat(response.currentUsage()).isEqualTo(100);
    }

    @Test
    @DisplayName("should be idempotent when same order ID is processed twice")
    void should_be_idempotent_when_activating_same_order_twice() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        Subscription first = subscriptionService.activateSubscription(userId, "BASIC", orderId, Instant.now());
        Subscription second = subscriptionService.activateSubscription(userId, "BASIC", orderId, Instant.now());

        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(subscriptionRepository.store).hasSize(1);
    }

    @Test
    @DisplayName("should stay idempotent via processed_events even when a subsequent renewal overwrites subscription.orderId")
    void should_be_idempotent_via_processed_events_when_old_order_replayed_after_renewal() {
        UUID userId = UUID.randomUUID();
        UUID order1 = UUID.randomUUID();
        UUID order2 = UUID.randomUUID();
        Instant now = Instant.now();

        Subscription first = subscriptionService.activateSubscription(userId, "BASIC", order1, now);
        Instant initialExpires = first.getExpiresAt();

        Subscription renewed = subscriptionService.activateSubscription(userId, "BASIC", order2, now.plusSeconds(60));
        Instant extendedExpires = renewed.getExpiresAt();
        assertThat(extendedExpires).isAfter(initialExpires.plus(29, ChronoUnit.DAYS));

        // Replay order1 after order2 updated subscription.orderId
        Subscription replayed = subscriptionService.activateSubscription(userId, "BASIC", order1, now);
        assertThat(replayed.getId()).isEqualTo(renewed.getId());
        assertThat(replayed.getExpiresAt()).isEqualTo(extendedExpires);
        assertThat(processedEventRepository.store).hasSize(2);
    }

    @Test
    @DisplayName("should carry over remaining quota and reset used count when renewing same plan")
    void should_carry_over_remaining_quota_and_reset_used_count_when_renewing_same_plan() {
        UUID userId = UUID.randomUUID();
        subscriptionService.activateSubscription(userId, "BASIC", UUID.randomUUID(), Instant.now());

        // BASIC has MAX_POSTS = 10 in test setup; consume 1 so 9 remain
        UsageConsumeResponse firstUse = subscriptionService.consumeUsage(userId, "MAX_POSTS", 1);
        assertThat(firstUse.remaining()).isEqualTo(9);

        // Renew BASIC -> new cycle grants 10 + 9 carried over = 19 effective limit, usedCount reset to 0
        subscriptionService.activateSubscription(userId, "BASIC", UUID.randomUUID(), Instant.now().plusSeconds(10));

        SubscriptionResponse snapshot = subscriptionService.getCurrentSubscription(userId);
        assertThat(snapshot.quotas().get("MAX_POSTS").limit()).isEqualTo(19);
        assertThat(snapshot.quotas().get("MAX_POSTS").used()).isEqualTo(0);
        assertThat(snapshot.quotas().get("MAX_POSTS").remaining()).isEqualTo(19);

        // Should be able to consume 19 posts in the renewed cycle, then fail on the 20th
        UsageConsumeResponse afterNineteen = subscriptionService.consumeUsage(userId, "MAX_POSTS", 19);
        assertThat(afterNineteen.remaining()).isEqualTo(0);

        assertThatThrownBy(() -> subscriptionService.consumeUsage(userId, "MAX_POSTS", 1))
                .isInstanceOf(QuotaExceededException.class);
    }

    // --- Fake In-Memory Repositories ---
    private static class FakePlanRepository implements PlanRepository {
        final Map<UUID, Plan> store = new HashMap<>();

        @Override public Optional<Plan> findByCode(String code) {
            return store.values().stream().filter(p -> p.getCode().equalsIgnoreCase(code)).findFirst();
        }
        @Override public Optional<Plan> findByCodeIgnoreCase(String code) { return findByCode(code); }
        @Override public List<Plan> findByIsActiveTrueOrderByPriceAsc() {
            return store.values().stream().filter(Plan::getIsActive).toList();
        }
        @Override public List<Plan> findAllActiveWithFeatures() { return findByIsActiveTrueOrderByPriceAsc(); }
        @Override public Optional<Plan> findByIdWithFeatures(UUID id) { return Optional.ofNullable(store.get(id)); }
        @Override public Optional<Plan> findByCodeWithFeatures(String code) { return findByCode(code); }
        @Override public <S extends Plan> S save(S entity) {
            if (entity.getId() == null) entity.setId(UUID.randomUUID());
            store.put(entity.getId(), entity);
            return entity;
        }
        @Override public Optional<Plan> findById(UUID uuid) { return Optional.ofNullable(store.get(uuid)); }
        @Override public boolean existsById(UUID uuid) { return store.containsKey(uuid); }
        @Override public List<Plan> findAll() { return new ArrayList<>(store.values()); }
        @Override public List<Plan> findAllById(Iterable<UUID> uuids) { return List.of(); }
        @Override public long count() { return store.size(); }
        @Override public void deleteById(UUID uuid) { store.remove(uuid); }
        @Override public void delete(Plan entity) { store.remove(entity.getId()); }
        @Override public void deleteAllById(Iterable<? extends UUID> uuids) {}
        @Override public void deleteAll(Iterable<? extends Plan> entities) {}
        @Override public void deleteAll() { store.clear(); }
        @Override public void flush() {}
        @Override public <S extends Plan> S saveAndFlush(S entity) { return save(entity); }
        @Override public <S extends Plan> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<Plan> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<UUID> uuids) {}
        @Override public void deleteAllInBatch() {}
        @Override public Plan getOne(UUID uuid) { return store.get(uuid); }
        @Override public Plan getById(UUID uuid) { return store.get(uuid); }
        @Override public Plan getReferenceById(UUID uuid) { return store.get(uuid); }
        @Override public <S extends Plan> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends Plan> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends Plan> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends Plan> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends Plan> long count(Example<S> example) { return 0; }
        @Override public <S extends Plan> boolean exists(Example<S> example) { return false; }
        @Override public <S extends Plan, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends Plan> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public List<Plan> findAll(Sort sort) { return findAll(); }
        @Override public Page<Plan> findAll(Pageable pageable) { return Page.empty(); }
    }

    private static class FakeSubscriptionRepository implements SubscriptionRepository {
        final Map<UUID, Subscription> store = new HashMap<>();

        @Override
        public List<Subscription> findActiveSubscriptionsByUserId(UUID userId, Instant now) {
            return store.values().stream()
                    .filter(s -> s.getUserId().equals(userId)
                            && s.getStatus() == SubscriptionStatus.ACTIVE
                            && s.getExpiresAt().isAfter(now))
                    .sorted((a, b) -> b.getExpiresAt().compareTo(a.getExpiresAt()))
                    .toList();
        }

        @Override
        public List<Subscription> findActiveSubscriptionsByUserIdWithLock(UUID userId, Instant now) {
            return findActiveSubscriptionsByUserId(userId, now);
        }

        @Override
        public Optional<Subscription> findByIdWithLock(UUID id) {
            return Optional.ofNullable(store.get(id));
        }

        @Override
        public Optional<Subscription> findByOrderId(UUID orderId) {
            return store.values().stream()
                    .filter(s -> orderId.equals(s.getOrderId()))
                    .findFirst();
        }

        @Override
        public int bulkUpdateStatus(List<UUID> ids, SubscriptionStatus status) {
            int count = 0;
            for (UUID id : ids) {
                Subscription s = store.get(id);
                if (s != null) {
                    s.setStatus(status);
                    count++;
                }
            }
            return count;
        }

        @Override
        public List<Subscription> findByUserIdOrderByCreatedAtDesc(UUID userId) {
            return store.values().stream().filter(s -> s.getUserId().equals(userId)).toList();
        }

        @Override
        public List<Subscription> findExpiredSubscriptions(SubscriptionStatus status, Instant now) {
            return store.values().stream()
                    .filter(s -> s.getStatus() == status && !s.getExpiresAt().isAfter(now))
                    .toList();
        }

        @Override
        public <S extends Subscription> S save(S entity) {
            if (entity.getId() == null) entity.setId(UUID.randomUUID());
            store.put(entity.getId(), entity);
            return entity;
        }

        @Override public Optional<Subscription> findById(UUID uuid) { return Optional.ofNullable(store.get(uuid)); }
        @Override public boolean existsById(UUID uuid) { return store.containsKey(uuid); }
        @Override public List<Subscription> findAll() { return new ArrayList<>(store.values()); }
        @Override public List<Subscription> findAllById(Iterable<UUID> uuids) { return List.of(); }
        @Override public long count() { return store.size(); }
        @Override public void deleteById(UUID uuid) { store.remove(uuid); }
        @Override public void delete(Subscription entity) { store.remove(entity.getId()); }
        @Override public void deleteAllById(Iterable<? extends UUID> uuids) {}
        @Override public void deleteAll(Iterable<? extends Subscription> entities) {}
        @Override public void deleteAll() { store.clear(); }
        @Override public void flush() {}
        @Override public <S extends Subscription> S saveAndFlush(S entity) { return save(entity); }
        @Override public <S extends Subscription> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<Subscription> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<UUID> uuids) {}
        @Override public void deleteAllInBatch() {}
        @Override public Subscription getOne(UUID uuid) { return store.get(uuid); }
        @Override public Subscription getById(UUID uuid) { return store.get(uuid); }
        @Override public Subscription getReferenceById(UUID uuid) { return store.get(uuid); }
        @Override public <S extends Subscription> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends Subscription> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends Subscription> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends Subscription> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends Subscription> long count(Example<S> example) { return 0; }
        @Override public <S extends Subscription> boolean exists(Example<S> example) { return false; }
        @Override public <S extends Subscription, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends Subscription> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public List<Subscription> findAll(Sort sort) { return findAll(); }
        @Override public Page<Subscription> findAll(Pageable pageable) { return Page.empty(); }
    }

    private static class FakeUsageCounterRepository implements UsageCounterRepository {
        final Map<String, UsageCounter> store = new HashMap<>();
        long idSeq = 1;

        private String key(UUID subId, String feature) {
            return subId + ":" + feature.toUpperCase();
        }

        @Override
        public List<UsageCounter> findBySubscriptionId(UUID subscriptionId) {
            return store.values().stream().filter(u -> u.getSubscription().getId().equals(subscriptionId)).toList();
        }

        @Override
        public Optional<UsageCounter> findBySubscriptionIdAndFeatureKey(UUID subscriptionId, String featureKey) {
            return Optional.ofNullable(store.get(key(subscriptionId, featureKey)));
        }

        @Override
        public Optional<UsageCounter> findBySubscriptionIdAndFeatureKeyAndPeriodStart(
                UUID subscriptionId, String featureKey, Instant periodStart) {
            return findBySubscriptionIdAndFeatureKey(subscriptionId, featureKey);
        }

        @Override
        public Optional<UsageCounter> findBySubscriptionIdAndFeatureKeyWithLock(UUID subscriptionId, String featureKey) {
            return findBySubscriptionIdAndFeatureKey(subscriptionId, featureKey);
        }

        @Override
        public <S extends UsageCounter> S save(S entity) {
            if (entity.getId() == null) entity.setId(idSeq++);
            store.put(key(entity.getSubscription().getId(), entity.getFeatureKey()), entity);
            return entity;
        }

        @Override public Optional<UsageCounter> findById(Long aLong) { return Optional.empty(); }
        @Override public boolean existsById(Long aLong) { return false; }
        @Override public List<UsageCounter> findAll() { return new ArrayList<>(store.values()); }
        @Override public List<UsageCounter> findAllById(Iterable<Long> longs) { return List.of(); }
        @Override public long count() { return store.size(); }
        @Override public void deleteById(Long aLong) {}
        @Override public void delete(UsageCounter entity) {}
        @Override public void deleteAllById(Iterable<? extends Long> longs) {}
        @Override public void deleteAll(Iterable<? extends UsageCounter> entities) {}
        @Override public void deleteAll() { store.clear(); }
        @Override public void flush() {}
        @Override public <S extends UsageCounter> S saveAndFlush(S entity) { return save(entity); }
        @Override public <S extends UsageCounter> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<UsageCounter> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<Long> longs) {}
        @Override public void deleteAllInBatch() {}
        @Override public UsageCounter getOne(Long aLong) { return null; }
        @Override public UsageCounter getById(Long aLong) { return null; }
        @Override public UsageCounter getReferenceById(Long aLong) { return null; }
        @Override public <S extends UsageCounter> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends UsageCounter> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends UsageCounter> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends UsageCounter> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends UsageCounter> long count(Example<S> example) { return 0; }
        @Override public <S extends UsageCounter> boolean exists(Example<S> example) { return false; }
        @Override public <S extends UsageCounter, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends UsageCounter> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public List<UsageCounter> findAll(Sort sort) { return findAll(); }
        @Override public Page<UsageCounter> findAll(Pageable pageable) { return Page.empty(); }
    }

    private static class FakeProcessedEventRepository implements ProcessedEventRepository {
        final Map<String, ProcessedEvent> store = new HashMap<>();

        @Override
        public Optional<ProcessedEvent> findByOrderId(UUID orderId) {
            return store.values().stream()
                    .filter(e -> orderId != null && orderId.equals(e.getOrderId()))
                    .findFirst();
        }

        @Override
        public <S extends ProcessedEvent> S save(S entity) {
            store.put(entity.getEventKey(), entity);
            return entity;
        }

        @Override
        public <S extends ProcessedEvent> S saveAndFlush(S entity) {
            return save(entity);
        }

        @Override public Optional<ProcessedEvent> findById(String s) { return Optional.ofNullable(store.get(s)); }
        @Override public boolean existsById(String s) { return store.containsKey(s); }
        @Override public List<ProcessedEvent> findAll() { return new ArrayList<>(store.values()); }
        @Override public List<ProcessedEvent> findAllById(Iterable<String> strings) { return List.of(); }
        @Override public long count() { return store.size(); }
        @Override public void deleteById(String s) { store.remove(s); }
        @Override public void delete(ProcessedEvent entity) { store.remove(entity.getEventKey()); }
        @Override public void deleteAllById(Iterable<? extends String> strings) {}
        @Override public void deleteAll(Iterable<? extends ProcessedEvent> entities) {}
        @Override public void deleteAll() { store.clear(); }
        @Override public void flush() {}
        @Override public <S extends ProcessedEvent> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<ProcessedEvent> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<String> strings) {}
        @Override public void deleteAllInBatch() {}
        @Override public ProcessedEvent getOne(String s) { return store.get(s); }
        @Override public ProcessedEvent getById(String s) { return store.get(s); }
        @Override public ProcessedEvent getReferenceById(String s) { return store.get(s); }
        @Override public <S extends ProcessedEvent> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends ProcessedEvent> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends ProcessedEvent> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends ProcessedEvent> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends ProcessedEvent> long count(Example<S> example) { return 0; }
        @Override public <S extends ProcessedEvent> boolean exists(Example<S> example) { return false; }
        @Override public <S extends ProcessedEvent, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends ProcessedEvent> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public List<ProcessedEvent> findAll(Sort sort) { return findAll(); }
        @Override public Page<ProcessedEvent> findAll(Pageable pageable) { return Page.empty(); }
    }
}

