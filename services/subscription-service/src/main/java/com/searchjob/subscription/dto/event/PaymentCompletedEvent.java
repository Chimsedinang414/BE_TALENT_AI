package com.searchjob.subscription.dto.event;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentCompletedEvent(
        UUID eventId,
        String eventType,
        UUID orderId,
        Long orderCode,
        UUID userId,
        @JsonAlias("user_email") String userEmail,
        String itemType,
        String itemId,
        BigDecimal amount,
        String currency,
        UUID transactionId,
        @JsonAlias("provider") String paymentProvider,
        @JsonAlias("providerTxnId") String providerTransactionId,
        Instant timestamp
) {
    public PaymentCompletedEvent(UUID orderId,
                                 Long orderCode,
                                 UUID userId,
                                 String itemType,
                                 String itemId,
                                 BigDecimal amount,
                                 String currency,
                                 UUID transactionId,
                                 String paymentProvider,
                                 String providerTransactionId,
                                 Instant timestamp) {
        this(null, "payment.completed", orderId, orderCode, userId, null, itemType, itemId,
                amount, currency, transactionId, paymentProvider, providerTransactionId, timestamp);
    }
}

