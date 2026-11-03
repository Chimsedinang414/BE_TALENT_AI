package com.searchjob.payment.gateway;

public record PaymentLinkResult(
        Long orderCode,
        String checkoutUrl,
        String qrCode,
        String paymentLinkId,
        String status
) {
}

