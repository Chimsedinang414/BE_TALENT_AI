package com.searchjob.subscription.application.service;

import com.searchjob.subscription.adapter.out.persistence.entity.Plan;
import com.searchjob.subscription.adapter.out.persistence.entity.PlanFeature;
import com.searchjob.subscription.adapter.out.persistence.entity.Subscription;
import com.searchjob.subscription.adapter.out.persistence.entity.SubscriptionStatus;
import com.searchjob.subscription.adapter.out.persistence.entity.UsageCounter;
import com.searchjob.subscription.adapter.out.persistence.repository.PlanRepository;
import com.searchjob.subscription.adapter.out.persistence.repository.ProcessedEventRepository;
import com.searchjob.subscription.adapter.out.persistence.repository.SubscriptionRepository;
import com.searchjob.subscription.adapter.out.persistence.repository.UsageCounterRepository;
import com.searchjob.subscription.application.port.in.SubscriptionUseCase;
import com.searchjob.subscription.application.port.in.UsageUseCase;
import com.searchjob.subscription.application.port.out.SubscriptionLifecycleOutboxPort;
import com.searchjob.subscription.domain.exception.QuotaExceededException;
import com.searchjob.subscription.domain.model.UsageResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.reset;

@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
@ActiveProfiles("test")
class SubscriptionTransactionIntegrationTest {

    private SubscriptionUseCase subscriptionUseCase;

    private UsageUseCase usageUseCase;

    // Retain transactional regression coverage for the legacy user-based use cases.
    // The production company/period flow is covered by CompanySubscriptionPostgresTest.
    @Autowired private com.searchjob.subscription.application.port.out.SubscriptionRepositoryPort subscriptionPort;
    @Autowired private com.searchjob.subscription.application.port.out.PlanRepositoryPort planPort;
    @Autowired private com.searchjob.subscription.application.port.out.UsageCounterRepositoryPort usagePort;
    @Autowired private com.searchjob.subscription.application.port.out.ProcessedEventRepositoryPort processedPort;
    @Autowired private com.searchjob.subscription.application.port.out.TransactionPort transactionPort;

    @Autowired
    private PlanRepository planRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Autowired
    private UsageCounterRepository usageCounterRepository;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private SubscriptionLifecycleOutboxPort lifecycleOutbox;

    private Plan freePlan;
    private Plan basicPlan;

    @BeforeEach
    void setUp() {
        subscriptionUseCase=new SubscriptionApplicationService(subscriptionPort,planPort,usagePort,processedPort,lifecycleOutbox,transactionPort);
        usageUseCase=new UsageApplicationService(subscriptionPort,usagePort,transactionPort);
        reset(lifecycleOutbox);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS subscription.outbox (
                    id BIGSERIAL PRIMARY KEY,
                    aggregate_id VARCHAR(100) NOT NULL,
                    event_type VARCHAR(100) NOT NULL,
                    payload JSON NOT NULL,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
                    published_at TIMESTAMP WITH TIME ZONE,
                    retry_count INTEGER NOT NULL DEFAULT 0,
                    dead_lettered_at TIMESTAMP WITH TIME ZONE,
                    last_error TEXT
                )
                """);
        jdbcTemplate.execute("DELETE FROM subscription.outbox");
        processedEventRepository.deleteAll();
        usageCounterRepository.deleteAll();
        subscriptionRepository.deleteAll();
        planRepository.deleteAll();

        freePlan = new Plan(
                UUID.randomUUID(), "FREE", "Goi Free", "Free",
                BigDecimal.ZERO, "VND", 30, true);
        freePlan.addFeature(new PlanFeature(freePlan, "MAX_POSTS", "2"));
        freePlan = planRepository.saveAndFlush(freePlan);

        basicPlan = new Plan(
                UUID.randomUUID(), "BASIC", "Goi Basic", "Basic",
                BigDecimal.valueOf(499000), "VND", 30, true);
        basicPlan.addFeature(new PlanFeature(basicPlan, "MAX_POSTS", "10"));
        basicPlan = planRepository.saveAndFlush(basicPlan);
    }

    @Test
    @DisplayName("consumeUsage locks quota row inside transaction without TransactionRequiredException and prevents overrun")
    void consumeUsage_locks_quota_inside_transaction_and_enforces_limit() {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        Subscription sub = subscriptionRepository.saveAndFlush(new Subscription(
                UUID.randomUUID(), userId, basicPlan, UUID.randomUUID(),
                SubscriptionStatus.ACTIVE, now.minus(1, ChronoUnit.DAYS), now.plus(29, ChronoUnit.DAYS)));
        usageCounterRepository.saveAndFlush(new UsageCounter(
                sub, "MAX_POSTS", 9, sub.getStartedAt(), sub.getExpiresAt()));

        UsageResult result = usageUseCase.consumeUsage(userId, "MAX_POSTS", 1);

        assertThat(result.used()).isEqualTo(10);
        assertThat(result.remaining()).isZero();
        UsageCounter persisted = usageCounterRepository
                .findBySubscriptionIdAndFeatureKey(sub.getId(), "MAX_POSTS")
                .orElseThrow();
        assertThat(persisted.getUsedCount()).isEqualTo(10);

        assertThatThrownBy(() -> usageUseCase.consumeUsage(userId, "MAX_POSTS", 1))
                .isInstanceOf(QuotaExceededException.class);
    }

    @Test
    @DisplayName("concurrent consumeUsage requests for the last remaining quota unit allow exactly one winner")
    void consumeUsage_concurrent_last_unit_allows_only_one() throws Exception {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        Subscription sub = subscriptionRepository.saveAndFlush(new Subscription(
                UUID.randomUUID(), userId, basicPlan, UUID.randomUUID(),
                SubscriptionStatus.ACTIVE, now.minus(1, ChronoUnit.DAYS), now.plus(29, ChronoUnit.DAYS)));
        usageCounterRepository.saveAndFlush(new UsageCounter(
                sub, "MAX_POSTS", 9, sub.getStartedAt(), sub.getExpiresAt()));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger quotaExceeded = new AtomicInteger();

        try {
            List<Future<?>> futures = List.of(
                    pool.submit(() -> runConcurrentConsume(userId, ready, start, successes, quotaExceeded)),
                    pool.submit(() -> runConcurrentConsume(userId, ready, start, successes, quotaExceeded))
            );
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> f : futures) {
                f.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(successes.get()).isEqualTo(1);
        assertThat(quotaExceeded.get()).isEqualTo(1);
        UsageCounter persisted = usageCounterRepository
                .findBySubscriptionIdAndFeatureKey(sub.getId(), "MAX_POSTS")
                .orElseThrow();
        assertThat(persisted.getUsedCount()).isEqualTo(10);
    }

    @Test
    @DisplayName("activateSubscription rolls back renewal if outbox fails so retry extends expiry only once")
    void activateSubscription_rolls_back_on_failure_and_retry_extends_once() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant initialExpiry = now.plus(10, ChronoUnit.DAYS);

        Subscription sub = subscriptionRepository.saveAndFlush(new Subscription(
                UUID.randomUUID(), userId, basicPlan, UUID.randomUUID(),
                SubscriptionStatus.ACTIVE, now.minus(20, ChronoUnit.DAYS), initialExpiry));
        UsageCounter counter = usageCounterRepository.saveAndFlush(new UsageCounter(
                sub, "MAX_POSTS", 7, sub.getStartedAt(), sub.getExpiresAt()));

        AtomicInteger attempts = new AtomicInteger();
        doAnswer(inv -> {
            if (attempts.incrementAndGet() == 1) {
                throw new IllegalStateException("Simulated outbox write failure");
            }
            return inv.callRealMethod();
        }).when(lifecycleOutbox).enqueueActivated(any());

        // Attempt 1 fails inside transaction -> everything must roll back
        assertThatThrownBy(() ->
                subscriptionUseCase.activateSubscription(userId, "recruiter@example.com", "BASIC", orderId, now))
                .isInstanceOf(IllegalStateException.class);

        Subscription afterFailedAttempt = subscriptionRepository.findById(sub.getId()).orElseThrow();
        UsageCounter counterAfterFailure = usageCounterRepository.findById(counter.getId()).orElseThrow();
        assertThat(afterFailedAttempt.getExpiresAt()).isEqualTo(initialExpiry);
        assertThat(counterAfterFailure.getUsedCount()).isEqualTo(7);
        assertThat(counterAfterFailure.getBonusLimit()).isZero();
        assertThat(processedEventRepository.existsById("payment.completed:order:" + orderId)).isFalse();

        // Attempt 2 (Kafka retry) succeeds -> extends expiry by exactly 30 days once
        doCallRealMethod().when(lifecycleOutbox).enqueueActivated(any());
        subscriptionUseCase.activateSubscription(userId, "recruiter@example.com", "BASIC", orderId, now);

        Subscription afterRetry = subscriptionRepository.findById(sub.getId()).orElseThrow();
        UsageCounter counterAfterRetry = usageCounterRepository.findById(counter.getId()).orElseThrow();
        Instant expectedExpiry = initialExpiry.plus(30, ChronoUnit.DAYS);
        assertThat(afterRetry.getExpiresAt()).isEqualTo(expectedExpiry);
        assertThat(counterAfterRetry.getUsedCount()).isZero();
        assertThat(counterAfterRetry.getBonusLimit()).isEqualTo(3);
        assertThat(processedEventRepository.existsById("payment.completed:order:" + orderId)).isTrue();

        // Attempt 3 (duplicate delivery) is idempotently skipped -> expiry unchanged
        subscriptionUseCase.activateSubscription(userId, "recruiter@example.com", "BASIC", orderId, now);
        assertThat(subscriptionRepository.findById(sub.getId()).orElseThrow().getExpiresAt())
                .isEqualTo(expectedExpiry);
    }

    @Test
    @DisplayName("activateSubscription atomically upgrades FREE to BASIC and expires overdue rows")
    void activateSubscription_upgrades_and_expires_overdue_atomically() {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        Subscription oldFree = subscriptionRepository.saveAndFlush(new Subscription(
                UUID.randomUUID(), userId, freePlan, null,
                SubscriptionStatus.ACTIVE, now.minus(5, ChronoUnit.DAYS), now.plus(25, ChronoUnit.DAYS)));

        UUID upgradeOrderId = UUID.randomUUID();
        subscriptionUseCase.activateSubscription(userId, "recruiter@example.com", "BASIC", upgradeOrderId, now);

        Subscription updatedFree = subscriptionRepository.findById(oldFree.getId()).orElseThrow();
        Subscription activeBasic = subscriptionRepository.findCurrentActiveByUserId(userId, now).orElseThrow();
        assertThat(updatedFree.getStatus()).isEqualTo(SubscriptionStatus.UPGRADED);
        assertThat(activeBasic.getPlan().getCode()).isEqualTo("BASIC");
        assertThat(activeBasic.getOrderId()).isEqualTo(upgradeOrderId);
        assertThat(activeBasic.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
    }

    @Test
    @DisplayName("consumeUsage concurrent first-time counter creation serializes via subscription lock without duplicate insert")
    void consumeUsage_concurrent_first_time_counter_creation_is_safe() throws Exception {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        Subscription sub = subscriptionRepository.saveAndFlush(new Subscription(
                UUID.randomUUID(), userId, basicPlan, UUID.randomUUID(),
                SubscriptionStatus.ACTIVE, now.minus(1, ChronoUnit.DAYS), now.plus(29, ChronoUnit.DAYS)));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger quotaExceeded = new AtomicInteger();

        try {
            List<Future<?>> futures = List.of(
                    pool.submit(() -> runConcurrentConsume(userId, ready, start, successes, quotaExceeded)),
                    pool.submit(() -> runConcurrentConsume(userId, ready, start, successes, quotaExceeded))
            );
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> f : futures) {
                f.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(successes.get()).isEqualTo(2);
        assertThat(quotaExceeded.get()).isZero();
        UsageCounter persisted = usageCounterRepository
                .findBySubscriptionIdAndFeatureKey(sub.getId(), "MAX_POSTS")
                .orElseThrow();
        assertThat(persisted.getUsedCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("activateSubscription expires overdue ACTIVE subscription before creating new subscription")
    void activateSubscription_expires_overdue_row_before_inserting_new() {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Subscription overdue = subscriptionRepository.saveAndFlush(new Subscription(
                UUID.randomUUID(), userId, freePlan, null,
                SubscriptionStatus.ACTIVE, now.minus(35, ChronoUnit.DAYS), now.minus(5, ChronoUnit.DAYS)));

        UUID orderId = UUID.randomUUID();
        subscriptionUseCase.activateSubscription(userId, "recruiter@example.com", "BASIC", orderId, now);

        Subscription refreshedOverdue = subscriptionRepository.findById(overdue.getId()).orElseThrow();
        Subscription activeBasic = subscriptionRepository.findCurrentActiveByUserId(userId, now).orElseThrow();
        assertThat(refreshedOverdue.getStatus()).isEqualTo(SubscriptionStatus.EXPIRED);
        assertThat(activeBasic.getPlan().getCode()).isEqualTo("BASIC");
        assertThat(activeBasic.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
    }

    private void runConcurrentConsume(UUID userId,
                                      CountDownLatch ready,
                                      CountDownLatch start,
                                      AtomicInteger successes,
                                      AtomicInteger quotaExceeded) {
        ready.countDown();
        try {
            start.await(5, TimeUnit.SECONDS);
            usageUseCase.consumeUsage(userId, "MAX_POSTS", 1);
            successes.incrementAndGet();
        } catch (QuotaExceededException e) {
            quotaExceeded.incrementAndGet();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
