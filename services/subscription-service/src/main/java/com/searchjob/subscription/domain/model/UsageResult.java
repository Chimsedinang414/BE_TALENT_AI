package com.searchjob.subscription.domain.model;

/**
 * Result of a quota consumption operation.
 *
 * @param featureKey   the feature that was consumed
 * @param remaining    units remaining after consumption
 * @param limit        total effective limit (base + bonus)
 * @param unlimited    true when the feature has UNLIMITED quota
 */
public record UsageResult(String featureKey, int remaining, int limit, boolean unlimited) {}
