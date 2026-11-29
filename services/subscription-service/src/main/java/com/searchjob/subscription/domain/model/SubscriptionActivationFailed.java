package com.searchjob.subscription.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SubscriptionActivationFailed(
        UUID eventId,
        Instant timestamp,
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
) {}
