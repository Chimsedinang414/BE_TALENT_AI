package com.searchjob.payment.domain.model;

import java.math.BigDecimal;
import java.time.Instant;

/** Verified webhook notification parsed from a payment gateway callback. */
public record PaymentWebhookNotification(
        Long orderCode,
        BigDecimal amount,
        String providerTransactionId,
        String providerOrderId,
        boolean successful,
        Instant eventTimestamp
) {
    public PaymentWebhookNotification(
            Long orderCode,
            BigDecimal amount,
            String providerTransactionId,
            String providerOrderId,
            boolean successful) {
        this(orderCode, amount, providerTransactionId, providerOrderId, successful, null);
    }
}
