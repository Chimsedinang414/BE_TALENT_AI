package com.searchjob.payment.domain.model;

import java.time.Instant;

/** Pure domain model representing a transactional outbox message pending relay to the message broker. */
public class OutboxEvent {

    private Long id;
    private String aggregateType;
    private String aggregateId;
    private String eventType;
    private String payload;
    private Instant createdAt;
    private Instant publishedAt;
    private int retryCount;
    private Instant deadLetteredAt;
    private String lastError;

    public OutboxEvent() {
    }

    public OutboxEvent(String aggregateType, String aggregateId, String eventType, String payload) {
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateId;
        this.eventType = eventType;
        this.payload = payload;
        this.retryCount = 0;
        this.createdAt = Instant.now();
    }

    public boolean hasReachedMaxRetries(int maxRetries) {
        return this.retryCount >= maxRetries;
    }

    public boolean isDeadLettered() {
        return this.deadLetteredAt != null;
    }

    public void markPublished(Instant timestamp) {
        this.publishedAt = timestamp != null ? timestamp : Instant.now();
        this.lastError = null;
    }

    public void incrementRetry() {
        this.retryCount++;
    }

    public void recordFailure(String error) {
        this.retryCount++;
        this.lastError = error;
    }

    public void markDeadLettered(Instant timestamp, String error) {
        this.deadLetteredAt = timestamp != null ? timestamp : Instant.now();
        this.lastError = error;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getAggregateType() { return aggregateType; }
    public void setAggregateType(String aggregateType) { this.aggregateType = aggregateType; }
    public String getAggregateId() { return aggregateId; }
    public void setAggregateId(String aggregateId) { this.aggregateId = aggregateId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getPublishedAt() { return publishedAt; }
    public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
    public int getRetryCount() { return retryCount; }
    public void setRetryCount(int retryCount) { this.retryCount = retryCount; }
    public Instant getDeadLetteredAt() { return deadLetteredAt; }
    public void setDeadLetteredAt(Instant deadLetteredAt) { this.deadLetteredAt = deadLetteredAt; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
}
