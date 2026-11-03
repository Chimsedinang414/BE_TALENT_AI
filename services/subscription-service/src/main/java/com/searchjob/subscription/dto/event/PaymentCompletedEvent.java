package com.searchjob.subscription.dto.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentCompletedEvent(
        UUID orderId,
        Long orderCode,
        UUID userId,
        String itemType,
        String itemId,
        BigDecimal amount,
        String currency,
        UUID transactionId,
        String paymentProvider,
        String providerTransactionId,
        Instant timestamp
) {
}

