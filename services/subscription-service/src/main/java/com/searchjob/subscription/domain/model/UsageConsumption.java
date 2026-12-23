package com.searchjob.subscription.domain.model;

import java.util.UUID;

/** Idempotent result of consuming a feature quota for a specific business operation. */
public record UsageConsumption(
    UUID referenceId,
    UUID companyId,
    UUID periodId,
    String featureKey,
    int quantity,
    int used,
    int limit,
    boolean unlimited) {
  public UsageResult result() {
    return new UsageResult(
        featureKey, used, unlimited ? Integer.MAX_VALUE : Math.max(0, limit - used), limit, unlimited);
  }
}
