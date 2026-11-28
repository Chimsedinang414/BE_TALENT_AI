package com.searchjob.payment.adapter.out.messaging.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Kafka integration event published when a payment fails. */
public record PaymentFailedEvent(
        UUID eventId,
        String eventType,
        Instant timestamp,
        UUID orderId,
        Long orderCode,
        UUID userId,
        String userEmail,
        BigDecimal amount,
        String currency,
        String provider,
        String errorCode,
        String errorMessage,
        Instant failedAt
) {
    public static PaymentFailedEvent of(UUID orderId, Long orderCode, UUID userId,
                                        BigDecimal amount, String currency, String provider,
                                        String errorCode, String errorMessage) {
        return of(orderId, orderCode, userId, null, amount, currency, provider, errorCode, errorMessage);
    }

    public static PaymentFailedEvent of(UUID orderId, Long orderCode, UUID userId, String userEmail,
                                        BigDecimal amount, String currency, String provider,
                                        String errorCode, String errorMessage) {
        return new PaymentFailedEvent(
                UUID.randomUUID(),
                "payment.failed",
                Instant.now(),
                orderId,
                orderCode,
                userId,
                userEmail,
                amount,
                currency,
                provider,
                errorCode,
                errorMessage,
                Instant.now()
        );
    }
}
