package com.searchjob.subscription.domain.model;

/**
 * Result of a quota consumption operation.
 *
 * @param featureKey   the feature that was consumed
 * @param used         total units used after consumption
 * @param remaining    units remaining after consumption
 * @param limit        total effective limit (base + bonus)
 * @param unlimited    true when the feature has UNLIMITED quota
 */
public record UsageResult(String featureKey, int used, int remaining, int limit, boolean unlimited) {

    public UsageResult(String featureKey, int remaining, int limit, boolean unlimited) {
        this(featureKey, unlimited ? 0 : Math.max(0, limit - remaining), remaining, limit, unlimited);
    }
}
