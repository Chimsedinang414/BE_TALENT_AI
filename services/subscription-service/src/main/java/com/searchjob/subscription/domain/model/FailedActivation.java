package com.searchjob.subscription.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

public record FailedActivation(
        UUID id,
        UUID orderId,
        Long orderCode,
        UUID userId,
        String itemId,
        BigDecimal amount,
        String currency,
        String paymentProvider,
        String errorCode,
        String errorMessage,
        String rawPayload,
        String status
) {}
