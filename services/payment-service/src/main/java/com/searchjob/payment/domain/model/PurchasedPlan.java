package com.searchjob.payment.domain.model;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** Immutable commercial terms captured before the customer pays. */
public record PurchasedPlan(
    UUID id,
    String code,
    String name,
    BigDecimal price,
    String currency,
    int durationDays,
    Map<String, String> features) {
  public PurchasedPlan {
    features = features == null ? Map.of() : Map.copyOf(features);
  }
}
