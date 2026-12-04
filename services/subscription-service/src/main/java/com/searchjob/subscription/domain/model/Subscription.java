package com.searchjob.subscription.domain.model;

import java.time.Instant;
import java.util.UUID;

public class Subscription {

    private final UUID id;
    private final UUID userId;

    private UUID companyId;
    private final Plan plan;
    private final UUID orderId;
    private SubscriptionStatus status;
    private final Instant startedAt;
    private Instant expiresAt;

    public Subscription(UUID id, UUID userId, Plan plan, UUID orderId,
                        SubscriptionStatus status, Instant startedAt, Instant expiresAt) {
        this.id = id;
        this.userId = userId;
        this.plan = plan;
        this.orderId = orderId;
        this.status = status;
        this.startedAt = startedAt;
        this.expiresAt = expiresAt;
    }

    public UUID getId() { return id; }
    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }

    public UUID getUserId() { return userId; }
    public Plan getPlan() { return plan; }
    public UUID getOrderId() { return orderId; }
    public SubscriptionStatus getStatus() { return status; }
    public void setStatus(SubscriptionStatus status) { this.status = status; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
}
