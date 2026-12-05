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

  void saveFeatureUsage(UUID periodId, String feature, int used);

  void enqueue(String type, UUID key, Map<String, Object> payload);
}
