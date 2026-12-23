package com.searchjob.subscription.application.service;

import com.searchjob.subscription.application.port.in.*;
import com.searchjob.subscription.application.port.out.*;
import com.searchjob.subscription.domain.exception.*;
import com.searchjob.subscription.domain.model.*;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Company entitlements, immutable billing periods and durable per-job hot-post grants. */
public class CompanySubscriptionApplicationService
    implements SubscriptionUseCase, CompanyHotPostUseCase, UsageUseCase {
  private final SubscriptionRepositoryPort subscriptions;
  private final PlanRepositoryPort plans;
  private final CompanyOwnershipPort ownership;
  private final CompanyEntitlementPort entitlements;
  private final SubscriptionLifecycleOutboxPort lifecycle;
  private final TransactionPort transactions;
  private final Clock clock;
  private final UsageCounterRepositoryPort legacyUsage;

  public CompanySubscriptionApplicationService(
      SubscriptionRepositoryPort subscriptions,
      PlanRepositoryPort plans,
      CompanyOwnershipPort ownership,
      CompanyEntitlementPort entitlements,
      SubscriptionLifecycleOutboxPort lifecycle,
      TransactionPort transactions,
      Clock clock,
      UsageCounterRepositoryPort legacyUsage) {
    this.subscriptions = subscriptions;
    this.plans = plans;
    this.ownership = ownership;
    this.entitlements = entitlements;
    this.lifecycle = lifecycle;
    this.transactions = transactions;
    this.clock = clock;
    this.legacyUsage = legacyUsage;
  }

  @Override
  public SubscriptionView getCurrentSubscription(UUID userId) {
    UUID company = ownership.requireOwnedCompany(userId);
    Instant readNow = clock.instant();
    // Fast-path (4.1): read-only transaction without pessimistic write lock when the company
    // already has a provisioned account, active subscription, and valid billing period.
    // Set SUBSCRIPTION_READ_FAST_PATH_ENABLED=false for instant rollback to the locked path.
    if (!"false".equalsIgnoreCase(System.getenv("SUBSCRIPTION_READ_FAST_PATH_ENABLED"))) {
      SubscriptionView fastView =
          transactions.inReadOnlyTransaction(
              () -> tryReadCurrentSubscription(userId, company, readNow));
      if (fastView != null) {
        return fastView;
      }
    }
    // Slow-path: first-time free provisioning, overdue expiry, or legacy migration needs write lock.
    return transactions.inTransaction(
        () -> {
          entitlements.lockCompany(company, userId);
          Instant now = clock.instant();
          Subscription sub = ensureSubscription(userId, company, now);
          SubscriptionPeriod period = entitlements.currentPeriod(sub.getId(), now).orElse(null);
          return buildSubscriptionView(userId, company, sub, period, now);
        });
  }

  private SubscriptionView tryReadCurrentSubscription(UUID userId, UUID company, Instant now) {
    Optional<UUID> owner = entitlements.companyAccountOwner(company);
    if (owner.isEmpty()) {
      return null;
    }
    if (!userId.equals(owner.get())) {
      throw new IllegalArgumentException(
          "Company ownership changed; entitlement transfer requires reconciliation");
    }
    Optional<Subscription> current =
        entitlements.activeSubscription(company, now).flatMap(subscriptions::findById);
    if (current.isEmpty()) {
      return null;
    }
    Subscription sub = current.get();
    Optional<SubscriptionPeriod> period = entitlements.currentPeriod(sub.getId(), now);
    if (period.isEmpty()) {
      return null;
    }
    return buildSubscriptionView(userId, company, sub, period.get(), now);
  }

  private SubscriptionView buildSubscriptionView(
      UUID userId, UUID company, Subscription sub, SubscriptionPeriod period, Instant now) {
    Plan plan = period != null ? period.plan() : freePlan();
    Map<String, Integer> usageByFeature = Map.of();
    if (period != null && !plan.features().isEmpty()) {
      List<String> usageKeys =
          plan.features().stream()
              .filter(
                  f ->
                      !"HOT_POSTS".equals(f.featureKey())
                          && !"true".equalsIgnoreCase(f.limitValue())
                          && !"false".equalsIgnoreCase(f.limitValue()))
              .map(PlanFeature::featureKey)
              .distinct()
              .toList();
      if (!usageKeys.isEmpty()) {
        usageByFeature = entitlements.featureUsages(period.id(), usageKeys);
      }
    }
    var quotas = new LinkedHashMap<String, SubscriptionView.QuotaDetail>();
    for (PlanFeature feature : plan.features()) {
      String key = feature.featureKey(), value = feature.limitValue();
      int used = usageByFeature.getOrDefault(key, 0);
      if ("HOT_POSTS".equals(key)) {
        int limit = period == null ? 0 : period.hotLimit();
        int hotUsed = period == null ? 0 : period.hotUsed();
        quotas.put(
            key,
            new SubscriptionView.QuotaDetail(limit, hotUsed, Math.max(0, limit - hotUsed)));
      } else if ("UNLIMITED".equalsIgnoreCase(value)) {
        quotas.put(key, new SubscriptionView.QuotaDetail("UNLIMITED", used, "UNLIMITED"));
      } else if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
        boolean enabled = Boolean.parseBoolean(value);
        quotas.put(key, new SubscriptionView.QuotaDetail(enabled, 0, enabled));
      } else {
        int limit = Integer.parseInt(value);
        quotas.put(
            key, new SubscriptionView.QuotaDetail(limit, used, Math.max(0, limit - used)));
      }
    }
    quotas.putIfAbsent("HOT_POSTS", new SubscriptionView.QuotaDetail(0, 0, 0));
    return new SubscriptionView(
        sub.getId(),
        userId,
        plan.code(),
        plan.name(),
        SubscriptionStatus.ACTIVE,
        period != null ? period.startsAt() : now,
        period != null ? period.endsAt() : sub.getExpiresAt(),
        quotas,
        company,
        period != null ? period.id() : null);
  }

  @Override
  public void activateSubscription(
      UUID userId, String email, String planId, UUID orderId, Instant paymentTime) {
    activateCompanySubscription(null, userId, email, planId, orderId, paymentTime, null);
  }

  @Override
  public void activateCompanySubscription(
      UUID beneficiary,
      UUID userId,
      String email,
      String planId,
      UUID orderId,
      Instant paymentTime,
      Plan purchasedPlan) {
    if (orderId == null) throw new IllegalArgumentException("A payment order is required");
    UUID company = ownership.requireOwnedCompany(userId);
    if (beneficiary != null && !beneficiary.equals(company))
      throw new IllegalArgumentException("Payment company does not belong to buyer");
    // Resolve remote ownership outside the database transaction.
    transactions.inTransaction(
        () -> {
          entitlements.lockOrder(orderId);
          entitlements.lockCompany(company, userId);
          if (entitlements.isRefunded(orderId)
              || entitlements.periodByOrder(orderId).isPresent()
              || entitlements.legacyOrderProcessed(orderId)) return null;
          Plan plan = purchasedPlan != null ? purchasedPlan : resolvePlan(planId);
          validatePlan(plan, planId);
          Instant now = clock.instant();
          Subscription current = ensureSubscription(userId, company, now);
          if (entitlements.periodByOrder(orderId).isPresent()) return null;
          Instant start = now;
          Subscription target;
          if (current.getPlan().id().equals(plan.id())) {
            start = current.getExpiresAt().isAfter(now) ? current.getExpiresAt() : now;
            current.setExpiresAt(start.plus(plan.durationDays(), ChronoUnit.DAYS));
            target = subscriptions.save(current);
          } else {
            // A change of paid plan starts immediately with a new allowance; no implicit proration.
            current.setStatus(SubscriptionStatus.UPGRADED);
            subscriptions.save(current);
            revoke(entitlements.revokePeriods(current.getId()));
            target =
                new Subscription(
                    UUID.randomUUID(),
                    userId,
                    plan,
                    orderId,
                    SubscriptionStatus.ACTIVE,
                    now,
                    now.plus(plan.durationDays(), ChronoUnit.DAYS));
            target.setCompanyId(company);
            target = subscriptions.save(target);
          }
          Instant end = start.plus(plan.durationDays(), ChronoUnit.DAYS);
          var period =
              new SubscriptionPeriod(
                  UUID.randomUUID(),
                  target.getId(),
                  company,
                  orderId,
                  plan,
                  start,
                  end,
                  hotLimit(plan),
                  0,
                  "VALID");
          entitlements.savePeriod(period);
          lifecycle.enqueueActivated(
              new SubscriptionActivated(
                  UUID.randomUUID(),
                  now,
                  target.getId(),
                  orderId,
                  userId,
                  email,
                  plan.code(),
                  plan.name(),
                  plan.price(),
                  plan.currency(),
                  start,
                  end,
                  company));
          return null;
        });
  }

  @Override
  public void requestHotPost(HotPostRequest request) {
    if (request.requestId() == null
        || request.companyId() == null
        || request.jobId() == null
        || request.deadline() == null)
      throw new IllegalArgumentException("Invalid hot-post request");
    transactions.inTransaction(
        () -> {
          entitlements.lockCompany(request.companyId(), null);
          var old = entitlements.receipt(request.requestId());
          if (old.isPresent()) {
            var receipt = old.get();
            if (!receipt.companyId().equals(request.companyId())
                || !receipt.jobId().equals(request.jobId()))
              throw new IllegalArgumentException("Hot-post idempotency key used for another job");
            reply(receipt);
            return null;
          }
          Instant now = clock.instant();
          var period =
              entitlements
                  .activeSubscription(request.companyId(), now)
                  .flatMap(id -> entitlements.currentPeriod(id, now))
                  .orElse(null);
          HotPostGrant grant = null;
          String error = null;
          if (!request.deadline().isAfter(now)) error = "JOB_EXPIRED";
          else if (period == null) error = "SUBSCRIPTION_REQUIRED";
          else {
            grant = entitlements.grantForJob(period.id(), request.jobId()).orElse(null);
            if (grant == null) {
              if (period.hotUsed() >= period.hotLimit()) error = "HOT_POST_QUOTA_EXCEEDED";
              else {
                Instant end =
                    period.endsAt().isBefore(request.deadline())
                        ? period.endsAt()
                        : request.deadline();
                grant =
                    new HotPostGrant(
                        UUID.randomUUID(),
                        request.companyId(),
                        period.id(),
                        period.subscriptionId(),
                        request.jobId(),
                        end,
                        "GRANTED");
                entitlements.savePeriod(period.consume());
                entitlements.saveGrant(grant);
              }
            }
          }
          var receipt =
              new HotPostReceipt(
                  request.requestId(),
                  request.companyId(),
                  request.jobId(),
                  grant != null ? grant.id() : null,
                  error);
          entitlements.saveReceipt(receipt);
          reply(receipt);
          return null;
        });
  }

  private void reply(HotPostReceipt receipt) {
    var payload = new LinkedHashMap<String, Object>();
    payload.put("requestId", receipt.requestId());
    payload.put("companyId", receipt.companyId());
    payload.put("jobId", receipt.jobId());
    HotPostGrant grant =
        receipt.grantId() != null ? entitlements.grant(receipt.grantId()).orElse(null) : null;
    if (grant != null) payload.put("grantId", grant.id());
    boolean valid =
        grant != null
            && "GRANTED".equals(grant.status())
            && grant.expiresAt().isAfter(clock.instant());
    if (valid) {
      payload.put("periodId", grant.periodId());
      payload.put("subscriptionId", grant.subscriptionId());
      payload.put("hotUntil", grant.expiresAt());
    } else
      payload.put(
          "errorCode", receipt.errorCode() != null ? receipt.errorCode() : "HOT_GRANT_REVOKED");
    entitlements.enqueue(
        valid ? "hot_post.granted" : "hot_post.rejected", receipt.companyId(), payload);
  }

  @Override
  public void releaseUnappliedGrant(UUID grantId) {
    transactions.inTransaction(
        () -> {
          entitlements
              .grant(grantId)
              .ifPresent(
                  grant -> {
                    entitlements.lockCompany(grant.companyId(), null);
                    entitlements.releaseGrant(grantId);
                  });
          return null;
        });
  }

  @Override
  public void refundOrder(UUID orderId) {
    transactions.inTransaction(
        () -> {
          entitlements.lockOrder(orderId);
          var period = entitlements.periodByOrder(orderId);
          if (period.isPresent()) entitlements.lockCompany(period.get().companyId(), null);
          entitlements.recordRefund(
              orderId); // Tombstone also protects refund-before-payment delivery.
          revoke(entitlements.revokeOrder(orderId));
          if (period.isPresent()) {
            var sub = subscriptions.findById(period.get().subscriptionId()).orElseThrow();
            if (sub.getStatus() == SubscriptionStatus.ACTIVE) {
              var end = entitlements.lastValidEnd(sub.getId());
              if (end.isEmpty() || !end.get().isAfter(clock.instant()))
                sub.setStatus(SubscriptionStatus.CANCELLED);
              else sub.setExpiresAt(end.get());
              subscriptions.save(sub);
            }
          }
          return null;
        });
  }

  private void revoke(List<HotPostGrant> grants) {
    for (var g : grants)
      entitlements.enqueue(
          "hot_post.revoked",
          g.companyId(),
          Map.of("grantId", g.id(), "companyId", g.companyId(), "jobId", g.jobId()));
  }

  @Override
  public UsageResult consumeUsage(UUID userId, String feature, int quantity) {
    return consumeUsage(userId, feature, quantity, null);
  }

  @Override
  public UsageResult consumeUsage(UUID userId, String feature, int quantity, UUID referenceId) {
    if (quantity <= 0) throw new IllegalArgumentException("Quantity must be positive");
    if ("HOT_POSTS".equals(feature))
      throw new IllegalArgumentException("HOT_POSTS requires the per-job grant workflow");
    UUID company = ownership.requireOwnedCompany(userId);
    return transactions.inTransaction(
        () -> {
          entitlements.lockCompany(company, userId);
          if (referenceId != null) {
            var previous = entitlements.usageConsumption(referenceId);
            if (previous.isPresent()) {
              UsageConsumption consumption = previous.get();
              if (!company.equals(consumption.companyId())
                  || !feature.equals(consumption.featureKey())
                  || quantity != consumption.quantity()) {
                throw new IllegalArgumentException(
                    "Usage idempotency key was already used for another operation");
              }
              return consumption.result();
            }
          }
          Subscription sub = ensureSubscription(userId, company, clock.instant());
          var period =
              entitlements
                  .currentPeriod(sub.getId(), clock.instant())
                  .orElseThrow(
                      () -> new SubscriptionNotFoundException("No valid entitlement period"));
          String value =
              period.plan().features().stream()
                  .filter(f -> f.featureKey().equals(feature))
                  .map(PlanFeature::limitValue)
                  .findFirst()
                  .orElse("0");
          if ("true".equalsIgnoreCase(value)) {
            return saveConsumption(
                referenceId, company, period.id(), feature, quantity, 1, 1, false);
          }
          if ("false".equalsIgnoreCase(value))
            throw new QuotaExceededException("Feature is disabled", feature, 0, 0);
          int used = entitlements.featureUsage(period.id(), feature);
          boolean unlimited = "UNLIMITED".equalsIgnoreCase(value);
          int limit = unlimited ? Integer.MAX_VALUE : Integer.parseInt(value);
          if ((long) used + quantity > limit)
            throw new QuotaExceededException("Feature quota exceeded", feature, limit, used);
          int next = Math.addExact(used, quantity);
          entitlements.saveFeatureUsage(period.id(), feature, next);
          return saveConsumption(
              referenceId, company, period.id(), feature, quantity, next, limit, unlimited);
        });
  }

  private UsageResult saveConsumption(
      UUID referenceId,
      UUID company,
      UUID periodId,
      String feature,
      int quantity,
      int used,
      int limit,
      boolean unlimited) {
    UsageConsumption consumption =
        new UsageConsumption(referenceId, company, periodId, feature, quantity, used, limit, unlimited);
    if (referenceId != null) entitlements.saveUsageConsumption(consumption);
    return consumption.result();
  }

  @Override
  public int expireOverdueSubscriptions() {
    return transactions.inTransaction(
        () -> {
          Instant now = clock.instant();
          int count = 0;
          for (var candidate : subscriptions.findExpired(now)) {
            if (candidate.getCompanyId() != null)
              entitlements.lockCompany(candidate.getCompanyId(), null);
            var latest = subscriptions.findById(candidate.getId()).orElse(null);
            if (latest == null
                || latest.getStatus() != SubscriptionStatus.ACTIVE
                || latest.getExpiresAt().isAfter(now)) continue;
            latest.setStatus(SubscriptionStatus.EXPIRED);
            subscriptions.save(latest);
            count++;
            lifecycle.enqueueExpired(
                new SubscriptionExpired(
                    UUID.randomUUID(),
                    now,
                    latest.getId(),
                    latest.getUserId(),
                    latest.getPlan().name(),
                    latest.getExpiresAt(),
                    latest.getCompanyId()));
          }
          return count;
        });
  }

  private Subscription ensureSubscription(UUID user, UUID company, Instant now) {
    var current = entitlements.activeSubscription(company, now).flatMap(subscriptions::findById);
    if (current.isPresent() && entitlements.hasPeriods(current.get().getId())) return current.get();
    var legacy = subscriptions.findCurrentActiveByUserId(user, now);
    if (legacy.isPresent()) {
      var sub = legacy.get();
      if (sub.getCompanyId() != null && !company.equals(sub.getCompanyId()))
        throw new IllegalArgumentException("Subscription belongs to another company");
      sub.setCompanyId(company);
      if (sub.getOrderId() != null && entitlements.isRefunded(sub.getOrderId())) {
        sub.setStatus(SubscriptionStatus.CANCELLED);
        subscriptions.save(sub);
        return ensureSubscription(user, company, now);
      }
      sub = subscriptions.save(sub);
      // Legacy paid packages get a single remaining period, never a guessed historical renewal
      // ledger.
      Plan original = sub.getPlan();
      var features = new ArrayList<PlanFeature>();
      for (var feature : original.features()) {
        var counter =
            legacyUsage.findBySubscriptionIdAndFeatureKey(sub.getId(), feature.featureKey());
        String limit = feature.limitValue();
        try {
          limit =
              String.valueOf(
                  Math.addExact(
                      Integer.parseInt(limit), counter.map(UsageCounter::getBonusLimit).orElse(0)));
        } catch (NumberFormatException ignored) {
        }
        features.add(new PlanFeature(feature.featureKey(), limit));
      }
      Plan plan =
          new Plan(
              original.id(),
              original.code(),
              original.name(),
              original.description(),
              original.price(),
              original.currency(),
              original.durationDays(),
              original.active(),
              features);
      var period =
          new SubscriptionPeriod(
              UUID.randomUUID(),
              sub.getId(),
              company,
              sub.getOrderId(),
              plan,
              sub.getStartedAt(),
              sub.getExpiresAt(),
              hotLimit(plan),
              0,
              "VALID");
      if (sub.getOrderId() == null || !entitlements.isRefunded(sub.getOrderId())) {
        entitlements.savePeriod(period);
        for (var feature : plan.features()) {
          int used =
              legacyUsage
                  .findBySubscriptionIdAndFeatureKey(sub.getId(), feature.featureKey())
                  .map(UsageCounter::getUsedCount)
                  .orElse(0);
          if (used > 0 && !"HOT_POSTS".equals(feature.featureKey()))
            entitlements.saveFeatureUsage(period.id(), feature.featureKey(), used);
        }
      }
      return sub;
    }
    subscriptions.expireOverdueByUserId(user, now);
    Plan free = freePlan();
    var sub =
        new Subscription(
            UUID.randomUUID(),
            user,
            free,
            null,
            SubscriptionStatus.ACTIVE,
            now,
            now.plus(free.durationDays(), ChronoUnit.DAYS));
    sub.setCompanyId(company);
    sub = subscriptions.save(sub);
    entitlements.savePeriod(
        new SubscriptionPeriod(
            UUID.randomUUID(),
            sub.getId(),
            company,
            null,
            free,
            now,
            sub.getExpiresAt(),
            0,
            0,
            "VALID"));
    return sub;
  }

  private Plan freePlan() {
    return plans
        .findByCodeWithFeatures("FREE")
        .orElseThrow(() -> new PlanNotFoundException("FREE plan is missing"));
  }

  private Plan resolvePlan(String id) {
    try {
      return plans
          .findByIdWithFeatures(UUID.fromString(id))
          .orElseThrow(() -> new PlanNotFoundException("Unknown plan"));
    } catch (IllegalArgumentException ex) {
      return plans
          .findByCodeWithFeatures(id)
          .orElseThrow(() -> new PlanNotFoundException("Unknown plan"));
    }
  }

  private int hotLimit(Plan plan) {
    return plan.features().stream()
        .filter(f -> "HOT_POSTS".equals(f.featureKey()))
        .mapToInt(f -> Integer.parseInt(f.limitValue()))
        .findFirst()
        .orElse(0);
  }

  private void validatePlan(Plan plan, String itemId) {
    if (!(plan.id().toString().equalsIgnoreCase(itemId) || plan.code().equalsIgnoreCase(itemId))
        || plan.durationDays() == null
        || plan.durationDays() <= 0
        || !Boolean.TRUE.equals(plan.active())
        || hotLimit(plan) < 0) throw new IllegalArgumentException("Invalid purchased plan terms");
  }
}
