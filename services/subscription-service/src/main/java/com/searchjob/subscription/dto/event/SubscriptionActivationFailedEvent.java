package com.searchjob.subscription.dto.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SubscriptionActivationFailedEvent(
        UUID eventId,
        String eventType,
        Instant timestamp,
        String sourceService,
        UUID orderId,
        Long orderCode,
        UUID userId,
        String itemType,
        String itemId,
        BigDecimal amount,
        String currency,
        String paymentProvider,
        String errorCode,
        String errorMessage
) {
    public static SubscriptionActivationFailedEvent of(UUID orderId, Long orderCode, UUID userId,
                                                       String itemType, String itemId, BigDecimal amount,
                                                       String currency, String paymentProvider,
                                                       String errorCode, String errorMessage) {
        return new SubscriptionActivationFailedEvent(
                UUID.randomUUID(),
                "subscription.activation_failed",
                Instant.now(),
                "subscription-service",
                orderId,
                orderCode,
                userId,
                itemType,
                itemId,
                amount,
                currency,
                paymentProvider,
                errorCode,
                errorMessage
        );
    }
}
