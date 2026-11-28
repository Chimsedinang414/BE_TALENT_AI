package com.searchjob.subscription.domain.model;

import java.time.Instant;
import java.util.UUID;

public class UsageCounter {

    private final Long id;
    private final UUID subscriptionId;
    private final String featureKey;
    private int usedCount;
    private int bonusLimit;
    private Instant periodStart;
    private Instant periodEnd;

    public UsageCounter(Long id, UUID subscriptionId, String featureKey, int usedCount, int bonusLimit,
                        Instant periodStart, Instant periodEnd) {
        this.id = id;
        this.subscriptionId = subscriptionId;
        this.featureKey = featureKey;
        this.usedCount = usedCount;
        this.bonusLimit = bonusLimit;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
    }

    public void increment(int amount) {
        usedCount += amount;
    }

    public void resetForRenewal(int carriedOverBonus, Instant newPeriodStart, Instant newPeriodEnd) {
        bonusLimit = Math.max(0, carriedOverBonus);
        usedCount = 0;
        if (newPeriodStart != null) {
            periodStart = newPeriodStart;
        }
        if (newPeriodEnd != null) {
            periodEnd = newPeriodEnd;
        }
    }

    public Long getId() { return id; }
    public UUID getSubscriptionId() { return subscriptionId; }
    public String getFeatureKey() { return featureKey; }
    public int getUsedCount() { return usedCount; }
    public int getBonusLimit() { return bonusLimit; }
    public Instant getPeriodStart() { return periodStart; }
    public Instant getPeriodEnd() { return periodEnd; }
}
