package com.searchjob.subscription.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.searchjob.subscription.application.port.in.*;
import com.searchjob.subscription.application.port.out.*;
import com.searchjob.subscription.domain.model.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Run against an isolated PostgreSQL using -Dhot.tests.postgres=true. Exercises actual
 * Flyway/JPA/JDBC transactions.
 */
@EnabledIfSystemProperty(named = "hot.tests.postgres", matches = "true")
@SpringBootTest(
    properties = {
      "spring.kafka.listener.auto-startup=false",
      "subscription.scheduling.enabled=false"
    })
@ActiveProfiles("test")
class CompanySubscriptionPostgresTest {
  static final Instant NOW = Instant.parse("2026-12-04T00:00:00Z");
  static final MutableClock CLOCK = new MutableClock();

  @TestConfiguration
  static class TimeConfig {
    @Bean
    @Primary
    Clock companyTestClock() {
      return CLOCK;
    }
  }

  @DynamicPropertySource
  static void db(DynamicPropertyRegistry p) {
    p.add(
        "spring.datasource.url",
        () ->
            System.getProperty(
                "hot.tests.postgres.url", "jdbc:postgresql://localhost:25439/jobs_qa"));
    p.add("spring.datasource.username", () -> "hot_test");
    p.add("spring.datasource.password", () -> "hot_test_local");
    p.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    p.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    p.add("spring.flyway.enabled", () -> true);
  }

  @Autowired SubscriptionUseCase subscriptions;
  @Autowired CompanyHotPostUseCase hotPosts;
  @Autowired PlanRepositoryPort plans;
  @Autowired JdbcTemplate jdbc;
  @MockitoBean CompanyOwnershipPort ownership;
  @MockitoSpyBean SubscriptionLifecycleOutboxPort lifecycle;

  @BeforeEach
  void setup() {
    CLOCK.now = NOW;
    reset(lifecycle);
    jdbc.execute("TRUNCATE subscription.subscriptions CASCADE");
    jdbc.execute(
        "TRUNCATE"
            + " subscription.company_accounts,subscription.order_locks,subscription.refunded_orders,subscription.outbox,subscription.processed_events");
    when(ownership.requireOwnedCompany(any())).thenAnswer(inv -> company(inv.getArgument(0)));
  }

  UUID company(UUID user) {
    return UUID.nameUUIDFromBytes(
        ("company:" + user).getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  UUID buy(UUID user, String code) {
    UUID order = UUID.randomUUID();
    subscriptions.activateCompanySubscription(
        company(user),
        user,
        "buyer@example.com",
        code,
        order,
        CLOCK.instant(),
        plans.findByCodeWithFeatures(code).orElseThrow());
    return order;
  }

  HotPostRequest request(UUID user) {
    return new HotPostRequest(
        UUID.randomUUID(),
        company(user),
        UUID.randomUUID(),
        CLOCK.instant().plusSeconds(86400 * 60L));
  }

  int used(UUID user) {
    return ((Number) subscriptions.getCurrentSubscription(user).quotas().get("HOT_POSTS").used())
        .intValue();
  }

  @Test
  void basicGrantsTenProGrantsFiftyAndRetriesDoNotSpendTwice() {
    UUID user = UUID.randomUUID();
    buy(user, "BASIC");
    var first = request(user);
    hotPosts.requestHotPost(first);
    hotPosts.requestHotPost(first);
    hotPosts.requestHotPost(
        new HotPostRequest(UUID.randomUUID(), first.companyId(), first.jobId(), first.deadline()));
    assertThat(used(user)).isEqualTo(1);
    for (int i = 1; i < 10; i++) hotPosts.requestHotPost(request(user));
    hotPosts.requestHotPost(request(user));
    assertThat(used(user)).isEqualTo(10);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM subscription.hot_requests WHERE"
                    + " error_code='HOT_POST_QUOTA_EXCEEDED'",
                Integer.class))
        .isEqualTo(1);
    UUID pro = UUID.randomUUID();
    buy(pro, "PRO");
    for (int i = 0; i < 51; i++) hotPosts.requestHotPost(request(pro));
    assertThat(used(pro)).isEqualTo(50);
    assertThat(subscriptions.getCurrentSubscription(pro).companyId()).isEqualTo(company(pro));
  }

  @Test
  void concurrentRequestsForLastUnitAllowExactlyOne() throws Exception {
    UUID user = UUID.randomUUID();
    buy(user, "BASIC");
    for (int i = 0; i < 9; i++) hotPosts.requestHotPost(request(user));
    var start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var a =
          pool.submit(
              () -> {
                await(start);
                hotPosts.requestHotPost(request(user));
              });
      var b =
          pool.submit(
              () -> {
                await(start);
                hotPosts.requestHotPost(request(user));
              });
      start.countDown();
      a.get(10, TimeUnit.SECONDS);
      b.get(10, TimeUnit.SECONDS);
    }
    assertThat(used(user)).isEqualTo(10);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM subscription.hot_requests WHERE"
                    + " error_code='HOT_POST_QUOTA_EXCEEDED'",
                Integer.class))
        .isEqualTo(1);
  }

  @Test
  void renewalCreatesFuturePeriodWithoutResettingCurrentUsage() {
    UUID user = UUID.randomUUID();
    buy(user, "BASIC");
    hotPosts.requestHotPost(request(user));
    var before = subscriptions.getCurrentSubscription(user);
    UUID renewal = buy(user, "BASIC");
    subscriptions.activateSubscription(user, null, "BASIC", renewal, NOW);
    var current = subscriptions.getCurrentSubscription(user);
    assertThat(current.periodId()).isEqualTo(before.periodId());
    assertThat(used(user)).isEqualTo(1);
    assertThat(current.expiresAt()).isEqualTo(NOW.plusSeconds(30L * 86400));
    CLOCK.now = NOW.plusSeconds(31L * 86400);
    var next = subscriptions.getCurrentSubscription(user);
    assertThat(next.periodId()).isNotEqualTo(before.periodId());
    assertThat(used(user)).isZero();
    assertThat(next.quotas().get("HOT_POSTS").limit()).isEqualTo(10);
  }

  @Test
  void upgradeRevokesOldHotGrantsAndStartsProImmediately() {
    UUID user = UUID.randomUUID();
    buy(user, "BASIC");
    hotPosts.requestHotPost(request(user));
    buy(user, "PRO");
    assertThat(subscriptions.getCurrentSubscription(user).planCode()).isEqualTo("PRO");
    assertThat(subscriptions.getCurrentSubscription(user).quotas().get("HOT_POSTS").remaining())
        .isEqualTo(50);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM subscription.hot_grants WHERE status='REVOKED'",
                Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM subscription.outbox WHERE event_type='hot_post.revoked'",
                Integer.class))
        .isEqualTo(1);
  }

  @Test
  void refundTargetsOnlyPurchasedPeriodAndProtectsOutOfOrderDelivery() {
    UUID user = UUID.randomUUID();
    UUID first = buy(user, "BASIC");
    hotPosts.requestHotPost(request(user));
    UUID renewal = buy(user, "BASIC");
    hotPosts.refundOrder(renewal);
    assertThat(subscriptions.getCurrentSubscription(user).planCode()).isEqualTo("BASIC");
    assertThat(used(user)).isEqualTo(1);
    hotPosts.refundOrder(first);
    assertThat(subscriptions.getCurrentSubscription(user).planCode()).isEqualTo("FREE");
    UUID order = UUID.randomUUID();
    hotPosts.refundOrder(order);
    subscriptions.activateSubscription(user, null, "PRO", order, NOW);
    assertThat(subscriptions.getCurrentSubscription(user).planCode()).isEqualTo("FREE");
  }

  @Test
  void outboxFailureRollsBackRenewalAndRetryExtendsExactlyOnce() {
    UUID user = UUID.randomUUID();
    buy(user, "BASIC");
    UUID order = UUID.randomUUID();
    doThrow(new IllegalStateException("outbox unavailable"))
        .when(lifecycle)
        .enqueueActivated(any());
    assertThatThrownBy(() -> subscriptions.activateSubscription(user, null, "BASIC", order, NOW))
        .isInstanceOf(IllegalStateException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM subscription.periods WHERE order_id=?", Integer.class, order))
        .isZero();
    doCallRealMethod().when(lifecycle).enqueueActivated(any());
    subscriptions.activateSubscription(user, null, "BASIC", order, NOW);
    subscriptions.activateSubscription(user, null, "BASIC", order, NOW);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM subscription.periods WHERE order_id=?", Integer.class, order))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                    "SELECT max(expires_at) FROM subscription.subscriptions WHERE status='ACTIVE'",
                    java.sql.Timestamp.class)
                .toInstant())
        .isEqualTo(NOW.plusSeconds(60L * 86400));
  }

  @Test
  void compensationReleasesOnlyAnUnappliedGrantOnce() {
    UUID user = UUID.randomUUID();
    buy(user, "BASIC");
    var r = request(user);
    hotPosts.requestHotPost(r);
    UUID grant =
        jdbc.queryForObject(
            "SELECT grant_id FROM subscription.hot_requests WHERE request_id=?",
            UUID.class,
            r.requestId());
    hotPosts.releaseUnappliedGrant(grant);
    hotPosts.releaseUnappliedGrant(grant);
    assertThat(used(user)).isZero();
    hotPosts.requestHotPost(r); // A stale retry cannot re-activate a released grant.
    assertThat(used(user)).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT payload->'payload'->>'errorCode' FROM subscription.outbox ORDER BY id DESC"
                    + " LIMIT 1",
                String.class))
        .isEqualTo("HOT_GRANT_REVOKED");
  }

  @Test
  void immutablePurchaseTermsSurviveCatalogChangeAndCompanyMismatchIsRejected() {
    UUID user = UUID.randomUUID();
    Plan purchased = plans.findByCodeWithFeatures("BASIC").orElseThrow();
    var features =
        purchased.features().stream()
            .map(f -> "HOT_POSTS".equals(f.featureKey()) ? new PlanFeature("HOT_POSTS", "4") : f)
            .toList();
    var snapshot =
        new Plan(
            purchased.id(),
            purchased.code(),
            purchased.name(),
            purchased.description(),
            purchased.price(),
            purchased.currency(),
            30,
            true,
            features);
    subscriptions.activateCompanySubscription(
        company(user), user, null, "BASIC", UUID.randomUUID(), NOW, snapshot);
    assertThat(subscriptions.getCurrentSubscription(user).quotas().get("HOT_POSTS").limit())
        .isEqualTo(4);
    assertThatThrownBy(
            () ->
                subscriptions.activateCompanySubscription(
                    UUID.randomUUID(), user, null, "PRO", UUID.randomUUID(), NOW, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(subscriptions.getCurrentSubscription(user).planCode()).isEqualTo("BASIC");
  }

  @Test
  void adoptsLegacyCompanyLinkWithoutLosingUsageAndDoesNotExtendRefundedTime() {
    UUID user = UUID.randomUUID(), sub = UUID.randomUUID(), order = UUID.randomUUID();
    UUID plan = plans.findByCodeWithFeatures("BASIC").orElseThrow().id();
    jdbc.update(
        "INSERT INTO"
            + " subscription.subscriptions(id,user_id,plan_id,order_id,status,started_at,expires_at)"
            + " VALUES (?,?,?,?,'ACTIVE',?,?)",
        sub,
        user,
        plan,
        order,
        java.sql.Timestamp.from(NOW.minusSeconds(86400)),
        java.sql.Timestamp.from(NOW.plusSeconds(29L * 86400)));
    jdbc.update(
        "INSERT INTO"
            + " subscription.usage_counters(subscription_id,feature_key,used_count,bonus_limit,period_start,period_end)"
            + " VALUES (?,'CV_SEARCH_LIMIT',3,4,?,?)",
        sub,
        java.sql.Timestamp.from(NOW.minusSeconds(86400)),
        java.sql.Timestamp.from(NOW.plusSeconds(29L * 86400)));
    var view = subscriptions.getCurrentSubscription(user);
    assertThat(view.companyId()).isEqualTo(company(user));
    assertThat(view.quotas().get("CV_SEARCH_LIMIT").limit()).isEqualTo(54);
    assertThat(view.quotas().get("CV_SEARCH_LIMIT").used()).isEqualTo(3);
    assertThat(view.quotas().get("HOT_POSTS").remaining()).isEqualTo(10);
    subscriptions.activateSubscription(user, null, "BASIC", order, NOW);
    assertThat(subscriptions.getCurrentSubscription(user).expiresAt()).isEqualTo(view.expiresAt());
    hotPosts.refundOrder(order);
    assertThat(subscriptions.getCurrentSubscription(user).planCode()).isEqualTo("FREE");
    buy(user, "BASIC");
    assertThat(subscriptions.getCurrentSubscription(user).expiresAt())
        .isEqualTo(NOW.plusSeconds(30L * 86400));
  }

  static void await(CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new RuntimeException(ex);
    }
  }

  static class MutableClock extends Clock {
    volatile Instant now = NOW;

    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    public Clock withZone(ZoneId zone) {
      return this;
    }

    public Instant instant() {
      return now;
    }
  }
}
