package com.searchjob.payment.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Pure domain entity representing a payment provider transaction tied to an order. */
public class Transaction {

    private UUID id;
    private UUID orderId;
    private String provider;
    private String providerTxnId;
    private String providerOrderId;
    private BigDecimal amount;
    private String currency;
    private TransactionStatus status;
    private String rawResponse;
    private Instant createdAt;

    public Transaction() {
    }

    public Transaction(UUID id, UUID orderId, String provider, String providerTxnId,
                       String providerOrderId, BigDecimal amount, String currency,
                       TransactionStatus status, String rawResponse) {
        this.id = id != null ? id : UUID.randomUUID();
        this.orderId = orderId;
        this.provider = provider;
        this.providerTxnId = providerTxnId;
        this.providerOrderId = providerOrderId;
        this.amount = amount;
        this.currency = currency != null ? currency : "VND";
        this.status = status;
        this.rawResponse = rawResponse;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getOrderId() { return orderId; }
    public void setOrderId(UUID orderId) { this.orderId = orderId; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getProviderTxnId() { return providerTxnId; }
    public void setProviderTxnId(String providerTxnId) { this.providerTxnId = providerTxnId; }
    public String getProviderOrderId() { return providerOrderId; }
    public void setProviderOrderId(String providerOrderId) { this.providerOrderId = providerOrderId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public TransactionStatus getStatus() { return status; }
    public void setStatus(TransactionStatus status) { this.status = status; }
    public String getRawResponse() { return rawResponse; }
    public void setRawResponse(String rawResponse) { this.rawResponse = rawResponse; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Transaction that = (Transaction) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
