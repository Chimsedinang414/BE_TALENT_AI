package com.searchjob.subscription.application.service;

import com.searchjob.subscription.domain.model.UsageResult;
import com.searchjob.subscription.application.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.application.port.out.TransactionPort;
import com.searchjob.subscription.application.port.out.UsageCounterRepositoryPort;
import com.searchjob.subscription.domain.exception.QuotaExceededException;
import com.searchjob.subscription.domain.exception.SubscriptionNotFoundException;
import com.searchjob.subscription.domain.model.Plan;
import com.searchjob.subscription.domain.model.PlanFeature;
import com.searchjob.subscription.domain.model.Subscription;
import com.searchjob.subscription.domain.model.SubscriptionStatus;
import com.searchjob.subscription.domain.model.UsageCounter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UsageApplicationServiceTest {

    private FakeSubscriptionRepo subscriptionRepo;
    private FakeUsageRepo usageRepo;
    private RecordingTransactionPort transactionPort;
    private UsageApplicationService service;

    private Subscription activeSubscription;
    private Plan plan;

    @BeforeEach
    void setUp() {
        subscriptionRepo = new FakeSubscriptionRepo();
        usageRepo = new FakeUsageRepo();
        transactionPort = new RecordingTransactionPort();
        service = new UsageApplicationService(subscriptionRepo, usageRepo, transactionPort);

        plan = new Plan(UUID.randomUUID(), "BASIC", "Basic Plan", "Desc",
                BigDecimal.valueOf(499000), "VND", 30, true, List.of(
                new PlanFeature("JOB_POST_LIMIT", "10"),
                new PlanFeature("UNLIMITED_SEARCH", "UNLIMITED"),
                new PlanFeature("AI_ASSISTANT", "false")));

        activeSubscription = new Subscription(UUID.randomUUID(), UUID.randomUUID(), plan, null,
                SubscriptionStatus.ACTIVE, Instant.now().minusSeconds(86400), Instant.now().plusSeconds(86400 * 29));
        subscriptionRepo.sub = activeSubscription;
    }

    @Test
    @DisplayName("consumeUsage throws SubscriptionNotFoundException when user has no active subscription")
    void should_throw_when_no_active_subscription() {
        subscriptionRepo.sub = null;
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> service.consumeUsage(userId, "JOB_POST_LIMIT", 1))
                .isInstanceOf(SubscriptionNotFoundException.class);
    }

    @Test
    @DisplayName("consumeUsage decrements quota and returns remaining units")
    void should_consume_quota_and_return_remaining() {
        UUID userId = activeSubscription.getUserId();
        UsageCounter counter = new UsageCounter(1L, activeSubscription.getId(), "JOB_POST_LIMIT", 3, 0,
                Instant.now().minusSeconds(86400), Instant.now().plusSeconds(86400 * 29));
        usageRepo.counters.put("JOB_POST_LIMIT", counter);

        UsageResult result = service.consumeUsage(userId, "JOB_POST_LIMIT", 2);

        assertThat(result.featureKey()).isEqualTo("JOB_POST_LIMIT");
        assertThat(result.remaining()).isEqualTo(5); // 10 - (3 + 2) = 5
        assertThat(result.limit()).isEqualTo(10);
        assertThat(result.unlimited()).isFalse();
        assertThat(counter.getUsedCount()).isEqualTo(5);
    }

    @Test
    @DisplayName("consumeUsage throws QuotaExceededException when requested exceeds remaining")
    void should_throw_when_exceeds_limit() {
        UUID userId = activeSubscription.getUserId();
        UsageCounter counter = new UsageCounter(1L, activeSubscription.getId(), "JOB_POST_LIMIT", 9, 0,
                Instant.now().minusSeconds(86400), Instant.now().plusSeconds(86400 * 29));
        usageRepo.counters.put("JOB_POST_LIMIT", counter);

        assertThatThrownBy(() -> service.consumeUsage(userId, "JOB_POST_LIMIT", 2))
                .isInstanceOf(QuotaExceededException.class)
                .hasMessageContaining("Đã vượt hạn mức");
    }

    @Test
    @DisplayName("consumeUsage handles UNLIMITED features without cap")
    void should_handle_unlimited() {
        UUID userId = activeSubscription.getUserId();
        UsageCounter counter = new UsageCounter(1L, activeSubscription.getId(), "UNLIMITED_SEARCH", 50, 0,
                Instant.now().minusSeconds(86400), Instant.now().plusSeconds(86400 * 29));
        usageRepo.counters.put("UNLIMITED_SEARCH", counter);

        UsageResult result = service.consumeUsage(userId, "UNLIMITED_SEARCH", 10);

        assertThat(result.unlimited()).isTrue();
        assertThat(counter.getUsedCount()).isEqualTo(60);
    }

    @Test
    @DisplayName("consumeUsage throws QuotaExceededException when feature is disabled ('false')")
    void should_throw_when_feature_disabled() {
        UUID userId = activeSubscription.getUserId();

        assertThatThrownBy(() -> service.consumeUsage(userId, "AI_ASSISTANT", 1))
                .isInstanceOf(QuotaExceededException.class)
                .hasMessageContaining("không được bật");
    }

    @Test
    @DisplayName("consumeUsage executes inside transaction and locks subscription and quota before updating")
    void should_execute_within_transaction_with_locks() {
        UUID userId = activeSubscription.getUserId();
        UsageCounter counter = new UsageCounter(1L, activeSubscription.getId(), "JOB_POST_LIMIT", 9, 0,
                Instant.now().minusSeconds(86400), Instant.now().plusSeconds(86400 * 29));
        usageRepo.counters.put("JOB_POST_LIMIT", counter);

        UsageResult result = service.consumeUsage(userId, "JOB_POST_LIMIT", 1);

        assertThat(result.used()).isEqualTo(10);
        assertThat(result.remaining()).isZero();
        assertThat(transactionPort.writeTransactions).isEqualTo(1);
        assertThat(subscriptionRepo.lockedLookupInsideTransaction).isTrue();
        assertThat(usageRepo.lockedLookupInsideTransaction).isTrue();
    }

    class FakeSubscriptionRepo implements SubscriptionRepositoryPort {
        Subscription sub;
        boolean lockedLookupInsideTransaction;

        @Override public Optional<Subscription> findCurrentActiveByUserId(UUID userId, Instant asOf) {
            return Optional.ofNullable(sub);
        }
        @Override public Optional<Subscription> findCurrentActiveByUserIdWithLock(UUID userId, Instant asOf) {
            lockedLookupInsideTransaction = transactionPort.active;
            return Optional.ofNullable(sub);
        }
        @Override public Optional<Subscription> findByOrderId(UUID orderId) { return Optional.empty(); }
        @Override public Optional<Subscription> findById(UUID id) { return Optional.empty(); }
        @Override public List<Subscription> findExpired(Instant asOf) { return List.of(); }
        @Override public Subscription save(Subscription subscription) { return subscription; }
        @Override public int bulkUpdateStatus(List<UUID> ids, SubscriptionStatus newStatus) { return 0; }
    }

    class FakeUsageRepo implements UsageCounterRepositoryPort {
        Map<String, UsageCounter> counters = new HashMap<>();
        boolean lockedLookupInsideTransaction;

        @Override public Optional<UsageCounter> findBySubscriptionIdAndFeatureKeyWithLock(UUID sId, String fKey) {
            lockedLookupInsideTransaction = transactionPort.active;
            return Optional.ofNullable(counters.get(fKey));
        }
        @Override public Optional<UsageCounter> findBySubscriptionIdAndFeatureKey(UUID sId, String fKey) {
            return Optional.ofNullable(counters.get(fKey));
        }
        @Override public UsageCounter save(UsageCounter counter) {
            counters.put(counter.getFeatureKey(), counter);
            return counter;
        }
    }

    static class RecordingTransactionPort implements TransactionPort {
        int writeTransactions;
        boolean active;

        @Override
        public <T> T inTransaction(Supplier<T> action) {
            writeTransactions++;
            boolean prev = active;
            active = true;
            try {
                return action.get();
            } finally {
                active = prev;
            }
        }
    }
}
