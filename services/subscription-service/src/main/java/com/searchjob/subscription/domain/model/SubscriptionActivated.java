package com.searchjob.subscription.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SubscriptionActivated(
    UUID eventId,
    Instant timestamp,
    UUID subscriptionId,
    UUID orderId,
    UUID userId,
    String userEmail,
    String planCode,
    String planName,
    BigDecimal amount,
    String currency,
    Instant validFrom,
    Instant validUntil,
    UUID companyId) {
  public SubscriptionActivated(
      UUID eventId,
      Instant timestamp,
      UUID subscriptionId,
      UUID orderId,
      UUID userId,
      String userEmail,
      String planCode,
      String planName,
      BigDecimal amount,
      String currency,
      Instant validFrom,
      Instant validUntil) {
    this(
        eventId,
        timestamp,
        subscriptionId,
        orderId,
        userId,
        userEmail,
        planCode,
        planName,
        amount,
        currency,
        validFrom,
        validUntil,
        null);
  }
}
