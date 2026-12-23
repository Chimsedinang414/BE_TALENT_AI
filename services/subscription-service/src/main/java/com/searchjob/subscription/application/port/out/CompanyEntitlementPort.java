package com.searchjob.subscription.application.port.out;

import com.searchjob.subscription.domain.model.*;
import java.time.Instant;
import java.util.*;

/**
 * Operations participate in the caller's transaction; lockCompany serializes purchases and grants.
 */
public interface CompanyEntitlementPort {
  void lockOrder(UUID orderId);

  void lockCompany(UUID companyId, UUID userId);

  /** Non-locking owner lookup for fast-path read-only subscription queries (4.1). */
  default Optional<UUID> companyAccountOwner(UUID companyId) {
    return Optional.empty();
  }

  Optional<UUID> activeSubscription(UUID companyId, Instant now);

  boolean hasPeriods(UUID subscriptionId);

  Optional<SubscriptionPeriod> currentPeriod(UUID subscriptionId, Instant now);

  Optional<SubscriptionPeriod> periodByOrder(UUID orderId);

  boolean legacyOrderProcessed(UUID orderId);

  Optional<Instant> lastValidEnd(UUID subscriptionId);

  void savePeriod(SubscriptionPeriod period);

  List<HotPostGrant> revokePeriods(UUID subscriptionId);

  List<HotPostGrant> revokeOrder(UUID orderId);

  boolean isRefunded(UUID orderId);

  void recordRefund(UUID orderId);

  Optional<HotPostReceipt> receipt(UUID requestId);

  void saveReceipt(HotPostReceipt receipt);

  Optional<HotPostGrant> grant(UUID grantId);

  Optional<HotPostGrant> grantForJob(UUID periodId, UUID jobId);

  void saveGrant(HotPostGrant grant);

  void releaseGrant(UUID grantId);

  int featureUsage(UUID periodId, String feature);

  /** Batch feature usage lookup (IN query) to avoid N+1 queries on subscription reads (4.1). */
  default Map<String, Integer> featureUsages(UUID periodId, Collection<String> features) {
    if (features == null || features.isEmpty()) {
      return Map.of();
    }
    var result = new LinkedHashMap<String, Integer>();
    for (String feature : features) {
      result.put(feature, featureUsage(periodId, feature));
    }
    return result;
  }

  void saveFeatureUsage(UUID periodId, String feature, int used);

  Optional<UsageConsumption> usageConsumption(UUID referenceId);

  void saveUsageConsumption(UsageConsumption consumption);

  void enqueue(String type, UUID key, Map<String, Object> payload);
}
