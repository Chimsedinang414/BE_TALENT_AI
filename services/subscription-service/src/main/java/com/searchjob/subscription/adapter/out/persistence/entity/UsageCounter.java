package com.searchjob.subscription.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "usage_counters", schema = "subscription",
        uniqueConstraints = @UniqueConstraint(name = "uq_sub_feature_period",
                columnNames = {"subscription_id", "feature_key", "period_start"}))
public class UsageCounter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subscription_id", nullable = false)
    private Subscription subscription;

    @Column(name = "feature_key", nullable = false, length = 100)
    private String featureKey;

    @Column(name = "used_count", nullable = false)
    private Integer usedCount = 0;

    @Column(name = "bonus_limit", nullable = false)
    private Integer bonusLimit = 0;

    @Column(name = "period_start", nullable = false)
    private Instant periodStart;

    @Column(name = "period_end", nullable = false)
    private Instant periodEnd;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public UsageCounter() {
    }

    public UsageCounter(Subscription subscription, String featureKey, Integer usedCount,
                        Instant periodStart, Instant periodEnd) {
        this.subscription = subscription;
        this.featureKey = featureKey;
        this.usedCount = usedCount;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
    }

    @PrePersist
    @PreUpdate
    protected void onSave() {
        this.updatedAt = Instant.now();
    }

    public void increment(int amount) {
        this.usedCount = (this.usedCount == null ? 0 : this.usedCount) + amount;
    }

    public void resetForRenewal(int carriedOverBonus, Instant newPeriodStart, Instant newPeriodEnd) {
        this.bonusLimit = Math.max(0, carriedOverBonus);
        this.usedCount = 0;
        if (newPeriodStart != null) {
            this.periodStart = newPeriodStart;
        }
        if (newPeriodEnd != null) {
            this.periodEnd = newPeriodEnd;
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Subscription getSubscription() {
        return subscription;
    }

    public void setSubscription(Subscription subscription) {
        this.subscription = subscription;
    }

    public String getFeatureKey() {
        return featureKey;
    }

    public void setFeatureKey(String featureKey) {
        this.featureKey = featureKey;
    }

    public Integer getUsedCount() {
        return usedCount;
    }

    public void setUsedCount(Integer usedCount) {
        this.usedCount = usedCount;
    }

    public Integer getBonusLimit() {
        return bonusLimit != null ? bonusLimit : 0;
    }

    public void setBonusLimit(Integer bonusLimit) {
        this.bonusLimit = bonusLimit != null ? bonusLimit : 0;
    }

    public Instant getPeriodStart() {
        return periodStart;
    }

    public void setPeriodStart(Instant periodStart) {
        this.periodStart = periodStart;
    }

    public Instant getPeriodEnd() {
        return periodEnd;
    }

    public void setPeriodEnd(Instant periodEnd) {
        this.periodEnd = periodEnd;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof UsageCounter that)) return false;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}

