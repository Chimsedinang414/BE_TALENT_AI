package com.searchjob.payment.dto.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentFailedEvent(
        UUID eventId,
        String eventType,
        Instant timestamp,
        UUID orderId,
        Long orderCode,
        UUID userId,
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
        return new PaymentFailedEvent(
                UUID.randomUUID(),
                "payment.failed",
                Instant.now(),
                orderId,
                orderCode,
                userId,
                amount,
                currency,
                provider,
                errorCode,
                errorMessage,
                Instant.now()
        );
    }
}

