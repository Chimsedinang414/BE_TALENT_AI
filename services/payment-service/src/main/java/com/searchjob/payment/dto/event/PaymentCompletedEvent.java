package com.searchjob.payment.dto.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentCompletedEvent(
        UUID eventId,
        String eventType,
        Instant timestamp,
        UUID orderId,
        Long orderCode,
        UUID userId,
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
        return new PaymentCompletedEvent(
                UUID.randomUUID(),
                "payment.completed",
                Instant.now(),
                orderId,
                orderCode,
                userId,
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

