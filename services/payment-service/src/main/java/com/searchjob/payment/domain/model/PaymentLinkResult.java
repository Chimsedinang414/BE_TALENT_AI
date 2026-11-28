package com.searchjob.payment.domain.model;

import java.math.BigDecimal;

/** Value object containing payment link or query status details returned by a payment provider. */
public record PaymentLinkResult(
        Long orderCode,
        String checkoutUrl,
        String qrCode,
        String paymentLinkId,
        String status,
        String providerTransactionId,
        BigDecimal paidAmount
) {
    public PaymentLinkResult(
            Long orderCode,
            String checkoutUrl,
            String qrCode,
            String paymentLinkId,
            String status) {
        this(orderCode, checkoutUrl, qrCode, paymentLinkId, status, null, null);
    }
}
