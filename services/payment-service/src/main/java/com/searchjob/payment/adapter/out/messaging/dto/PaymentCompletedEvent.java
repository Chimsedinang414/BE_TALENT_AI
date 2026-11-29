package com.searchjob.payment.adapter.out.messaging.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Kafka integration event published when a payment succeeds. */
public record PaymentCompletedEvent(
        UUID eventId,
        String eventType,
        Instant timestamp,
        UUID orderId,
        Long orderCode,
        UUID userId,
        String userEmail,
        String itemType,
        String itemId,
        BigDecimal amount,
        String currency,
        UUID transactionId,
        String provider,
        String providerTxnId,
        Instant paidAt
) {
    public static PaymentCompletedEvent of(UUID orderId, Long orderCode, UUID userId,
                                           String itemType, String itemId, BigDecimal amount,
                                           String currency, UUID transactionId, String provider,
                                           String providerTxnId, Instant paidAt) {
        return of(orderId, orderCode, userId, null, itemType, itemId, amount, currency,
                transactionId, provider, providerTxnId, paidAt);
    }

    public static PaymentCompletedEvent of(UUID orderId, Long orderCode, UUID userId, String userEmail,
                                           String itemType, String itemId, BigDecimal amount,
                                           String currency, UUID transactionId, String provider,
                                           String providerTxnId, Instant paidAt) {
        return new PaymentCompletedEvent(
                UUID.randomUUID(),
                "payment.completed",
                Instant.now(),
                orderId,
                orderCode,
                userId,
                userEmail,
                itemType,
                itemId,
                amount,
                currency,
                transactionId,
                provider,
                providerTxnId,
                paidAt
        );
    }
}
