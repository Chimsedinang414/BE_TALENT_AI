package com.searchjob.subscription.domain.model;

import java.time.Instant;
import java.util.UUID;

public record SubscriptionExpired(
    UUID eventId,
    Instant timestamp,
    UUID subscriptionId,
    UUID userId,
    String planName,
    Instant expiresAt,
    UUID companyId) {
  public SubscriptionExpired(
      UUID eventId,
      Instant timestamp,
      UUID subscriptionId,
      UUID userId,
      String planName,
      Instant expiresAt) {
    this(eventId, timestamp, subscriptionId, userId, planName, expiresAt, null);
  }
}
