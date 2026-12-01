package com.searchjob.payment.domain.model;

import java.math.BigDecimal;

/** Command value object sent to a payment gateway adapter to trigger a refund. */
public record RefundCommand(
        Long orderCode,
        String providerTransactionId,
        String providerOrderId,
        BigDecimal amount,
        String reason,
        String refundReference
) {
}
