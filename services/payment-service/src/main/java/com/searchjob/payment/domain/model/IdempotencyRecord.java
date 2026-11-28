package com.searchjob.payment.domain.model;

import java.time.Instant;

/** Pure domain model storing cached idempotent responses keyed by Idempotency-Key. */
public class IdempotencyRecord {

    private String key;
    private String requestHash;
    private int responseStatus;
    private String responseBody;
    private Instant createdAt;
    private Instant expiresAt;

    public IdempotencyRecord() {
    }

    public IdempotencyRecord(String key, String requestHash, int responseStatus,
                             String responseBody, Instant expiresAt) {
        this.key = key;
        this.requestHash = requestHash;
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
        this.expiresAt = expiresAt;
        this.createdAt = Instant.now();
    }

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }
    public String getRequestHash() { return requestHash; }
    public void setRequestHash(String requestHash) { this.requestHash = requestHash; }
    public int getResponseStatus() { return responseStatus; }
    public void setResponseStatus(int responseStatus) { this.responseStatus = responseStatus; }
    public String getResponseBody() { return responseBody; }
    public void setResponseBody(String responseBody) { this.responseBody = responseBody; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
}
