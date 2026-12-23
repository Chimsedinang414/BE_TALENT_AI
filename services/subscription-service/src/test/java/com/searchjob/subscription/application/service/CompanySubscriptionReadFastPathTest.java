package com.searchjob.subscription.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.searchjob.subscription.domain.model.SubscriptionView;
import com.searchjob.subscription.application.port.out.CompanyEntitlementPort;
import com.searchjob.subscription.application.port.out.CompanyOwnershipPort;
import com.searchjob.subscription.application.port.out.PlanRepositoryPort;
import com.searchjob.subscription.application.port.out.SubscriptionLifecycleOutboxPort;
import com.searchjob.subscription.application.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.application.port.out.TransactionPort;
import com.searchjob.subscription.application.port.out.UsageCounterRepositoryPort;
import com.searchjob.subscription.domain.model.Plan;
import com.searchjob.subscription.domain.model.PlanFeature;
import com.searchjob.subscription.domain.model.Subscription;
import com.searchjob.subscription.domain.model.SubscriptionPeriod;
import com.searchjob.subscription.domain.model.SubscriptionStatus;
import com.searchjob.subscription.domain.model.UsageConsumption;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CompanySubscriptionReadFastPathTest {

  private SubscriptionRepositoryPort subscriptions;
  private PlanRepositoryPort plans;
  private CompanyOwnershipPort ownership;
  private CompanyEntitlementPort entitlements;
  private SubscriptionLifecycleOutboxPort lifecycle;
  private UsageCounterRepositoryPort legacyUsage;
  private AtomicInteger readOnlyTxCount;
  private AtomicInteger writeTxCount;
  private CompanySubscriptionApplicationService service;
  private Instant now;

  @BeforeEach
  void setUp() {
    subscriptions = mock(SubscriptionRepositoryPort.class);
    plans = mock(PlanRepositoryPort.class);
    ownership = mock(CompanyOwnershipPort.class);
    entitlements = mock(CompanyEntitlementPort.class);
    lifecycle = mock(SubscriptionLifecycleOutboxPort.class);
    legacyUsage = mock(UsageCounterRepositoryPort.class);
    readOnlyTxCount = new AtomicInteger();
    writeTxCount = new AtomicInteger();
    now = Instant.parse("2026-12-17T15:00:00Z");

    TransactionPort transactions =
        new TransactionPort() {
          @Override
          public <T> T inTransaction(Supplier<T> action) {
            writeTxCount.incrementAndGet();
            return action.get();
          }

          @Override
          public <T> T inReadOnlyTransaction(Supplier<T> action) {
            readOnlyTxCount.incrementAndGet();
            return action.get();
          }
        };

    service =
        new CompanySubscriptionApplicationService(
            subscriptions,
            plans,
            ownership,
            entitlements,
            lifecycle,
            transactions,
            Clock.fixed(now, ZoneOffset.UTC),
            legacyUsage);
  }

  @Test
  void should_useReadOnlyFastPathWithoutLockAndBatchFeatureUsages_when_subscriptionExists() {
    UUID userId = UUID.randomUUID();
    UUID companyId = UUID.randomUUID();
    UUID subId = UUID.randomUUID();
    UUID periodId = UUID.randomUUID();
    Plan proPlan =
        new Plan(
            UUID.randomUUID(),
            "PRO",
            "Pro Plan",
            null,
            BigDecimal.valueOf(499000),
            "VND",
            30,
            true,
            List.of(
                new PlanFeature("MAX_POSTS", "10"),
                new PlanFeature("AI_MATCH", "UNLIMITED"),
                new PlanFeature("PRIORITY_SUPPORT", "true"),
                new PlanFeature("HOT_POSTS", "5")));
    Subscription sub =
        new Subscription(
            subId,
            userId,
            proPlan,
            null,
            SubscriptionStatus.ACTIVE,
            now.minus(5, ChronoUnit.DAYS),
            now.plus(25, ChronoUnit.DAYS));
    sub.setCompanyId(companyId);
    SubscriptionPeriod period =
        new SubscriptionPeriod(
            periodId,
            subId,
            companyId,
            null,
            proPlan,
            now.minus(5, ChronoUnit.DAYS),
            now.plus(25, ChronoUnit.DAYS),
            5,
            2,
            "VALID");

    when(ownership.requireOwnedCompany(userId)).thenReturn(companyId);
    when(entitlements.companyAccountOwner(companyId)).thenReturn(Optional.of(userId));
    when(entitlements.activeSubscription(companyId, now)).thenReturn(Optional.of(subId));
    when(subscriptions.findById(subId)).thenReturn(Optional.of(sub));
    when(entitlements.currentPeriod(subId, now)).thenReturn(Optional.of(period));
    when(entitlements.featureUsages(eq(periodId), any()))
        .thenReturn(Map.of("MAX_POSTS", 3, "AI_MATCH", 7));

    SubscriptionView view = service.getCurrentSubscription(userId);

    assertThat(readOnlyTxCount.get()).isEqualTo(1);
    assertThat(writeTxCount.get()).isZero();
    verify(entitlements, never()).lockCompany(any(), any());
    verify(entitlements, never()).featureUsage(any(), any());
    verify(entitlements, times(1)).featureUsages(eq(periodId), eq(List.of("MAX_POSTS", "AI_MATCH")));

    assertThat(view.planCode()).isEqualTo("PRO");
    assertThat(view.quotas().get("MAX_POSTS")).isEqualTo(new SubscriptionView.QuotaDetail(10, 3, 7));
    assertThat(view.quotas().get("AI_MATCH"))
        .isEqualTo(new SubscriptionView.QuotaDetail("UNLIMITED", 7, "UNLIMITED"));
    assertThat(view.quotas().get("PRIORITY_SUPPORT"))
        .isEqualTo(new SubscriptionView.QuotaDetail(true, 0, true));
    assertThat(view.quotas().get("HOT_POSTS")).isEqualTo(new SubscriptionView.QuotaDetail(5, 2, 3));
  }

  @Test
  void should_rejectOnFastPath_when_companyAccountOwnerDoesNotMatch() {
    UUID userId = UUID.randomUUID();
    UUID otherOwner = UUID.randomUUID();
    UUID companyId = UUID.randomUUID();

    when(ownership.requireOwnedCompany(userId)).thenReturn(companyId);
    when(entitlements.companyAccountOwner(companyId)).thenReturn(Optional.of(otherOwner));

    assertThatThrownBy(() -> service.getCurrentSubscription(userId))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Company ownership changed");
    verify(entitlements, never()).lockCompany(any(), any());
    assertThat(writeTxCount.get()).isZero();
  }

  @Test
  void should_fallbackToWriteLockSlowPath_when_companyAccountNotProvisionedYet() {
    UUID userId = UUID.randomUUID();
    UUID companyId = UUID.randomUUID();
    Plan freePlan =
        new Plan(
            UUID.randomUUID(),
            "FREE",
            "Free Plan",
            null,
            BigDecimal.ZERO,
            "VND",
            365,
            true,
            List.of(new PlanFeature("MAX_POSTS", "3")));

    when(ownership.requireOwnedCompany(userId)).thenReturn(companyId);
    when(entitlements.companyAccountOwner(companyId)).thenReturn(Optional.empty());
    when(entitlements.activeSubscription(companyId, now)).thenReturn(Optional.empty());
    when(subscriptions.findCurrentActiveByUserId(userId, now)).thenReturn(Optional.empty());
    when(plans.findByCodeWithFeatures("FREE")).thenReturn(Optional.of(freePlan));
    when(subscriptions.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));
    when(entitlements.currentPeriod(any(), eq(now))).thenReturn(Optional.empty());

    SubscriptionView view = service.getCurrentSubscription(userId);

    assertThat(readOnlyTxCount.get()).isEqualTo(1);
    assertThat(writeTxCount.get()).isEqualTo(1);
    verify(entitlements, times(1)).lockCompany(companyId, userId);
    verify(entitlements, times(1)).savePeriod(any(SubscriptionPeriod.class));
    assertThat(view.planCode()).isEqualTo("FREE");
  }

  @Test
  void shouldConsumeQuotaOnlyOnce_whenSameBusinessReferenceIsRetried() {
    UUID userId = UUID.randomUUID();
    UUID companyId = UUID.randomUUID();
    UUID subId = UUID.randomUUID();
    UUID periodId = UUID.randomUUID();
    UUID referenceId = UUID.randomUUID();
    Plan plan =
        new Plan(
            UUID.randomUUID(),
            "FREE",
            "Free",
            null,
            BigDecimal.ZERO,
            "VND",
            30,
            true,
            List.of(new PlanFeature("MAX_POSTS", "2")));
    Subscription subscription =
        new Subscription(
            subId,
            userId,
            plan,
            null,
            SubscriptionStatus.ACTIVE,
            now,
            now.plus(30, ChronoUnit.DAYS));
    subscription.setCompanyId(companyId);
    SubscriptionPeriod period =
        new SubscriptionPeriod(
            periodId,
            subId,
            companyId,
            null,
            plan,
            now,
            now.plus(30, ChronoUnit.DAYS),
            0,
            0,
            "VALID");
    UsageConsumption previous =
        new UsageConsumption(referenceId, companyId, periodId, "MAX_POSTS", 1, 1, 2, false);

    when(ownership.requireOwnedCompany(userId)).thenReturn(companyId);
    when(entitlements.usageConsumption(referenceId))
        .thenReturn(Optional.empty(), Optional.of(previous));
    when(entitlements.activeSubscription(companyId, now)).thenReturn(Optional.of(subId));
    when(entitlements.hasPeriods(subId)).thenReturn(true);
    when(subscriptions.findById(subId)).thenReturn(Optional.of(subscription));
    when(entitlements.currentPeriod(subId, now)).thenReturn(Optional.of(period));
    when(entitlements.featureUsage(periodId, "MAX_POSTS")).thenReturn(0);

    var first = service.consumeUsage(userId, "MAX_POSTS", 1, referenceId);
    var retry = service.consumeUsage(userId, "MAX_POSTS", 1, referenceId);

    assertThat(first).isEqualTo(retry);
    assertThat(first.used()).isEqualTo(1);
    assertThat(first.remaining()).isEqualTo(1);
    verify(entitlements).saveFeatureUsage(periodId, "MAX_POSTS", 1);
    verify(entitlements).saveUsageConsumption(previous);
  }
}
