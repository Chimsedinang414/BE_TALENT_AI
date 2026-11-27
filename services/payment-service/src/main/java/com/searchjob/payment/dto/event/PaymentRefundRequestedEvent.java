package com.searchjob.payment.dto.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentRefundRequestedEvent(
        UUID eventId,
        String eventType,
        Instant timestamp,
        UUID refundId,
        UUID orderId,
        Long orderCode,
        UUID userId,
        String itemType,
        String itemId,
        BigDecimal amount,
        String currency,
        String provider,
        String status,
        String reason,
        String source
) {
    public static PaymentRefundRequestedEvent of(UUID refundId, UUID orderId, Long orderCode, UUID userId,
                                                   String itemType, String itemId, BigDecimal amount,
                                                   String currency, String provider, String status,
                                                   String reason, String source) {
        return new PaymentRefundRequestedEvent(
                UUID.randomUUID(),
                "payment.refund_requested",
                Instant.now(),
                refundId,
                orderId,
                orderCode,
                userId,
                itemType,
                itemId,
                amount,
                currency,
                provider,
                status,
                reason,
                source
        );
    }
}
