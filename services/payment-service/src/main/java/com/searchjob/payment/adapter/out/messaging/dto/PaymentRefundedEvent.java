package com.searchjob.payment.adapter.out.messaging.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Kafka integration event published when an order refund completes. */
public record PaymentRefundedEvent(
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
        String providerRefundId,
        String reason,
        String source,
        Instant refundedAt
) {
    public static PaymentRefundedEvent of(UUID refundId, UUID orderId, Long orderCode, UUID userId,
                                          String itemType, String itemId, BigDecimal amount,
                                          String currency, String provider, String providerRefundId,
                                          String reason, String source, Instant refundedAt) {
        Instant now = Instant.now();
        return new PaymentRefundedEvent(
                UUID.randomUUID(),
                "payment.refunded",
                now,
                refundId,
                orderId,
                orderCode,
                userId,
                itemType,
                itemId,
                amount,
                currency,
                provider,
                providerRefundId,
                reason,
                source,
                refundedAt != null ? refundedAt : now
        );
    }
}
