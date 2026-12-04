package com.searchjob.subscription.domain.model;

import java.time.Instant;
import java.util.UUID;

/** One purchased billing period. Renewals never reset an earlier period's usage. */
public record SubscriptionPeriod(
    UUID id,
    UUID subscriptionId,
    UUID companyId,
    UUID orderId,
    Plan plan,
    Instant startsAt,
    Instant endsAt,
    int hotLimit,
    int hotUsed,
    String status) {
  public SubscriptionPeriod consume() {
    return new SubscriptionPeriod(
        id,
        subscriptionId,
        companyId,
        orderId,
        plan,
        startsAt,
        endsAt,
        hotLimit,
        hotUsed + 1,
        status);
  }
}
