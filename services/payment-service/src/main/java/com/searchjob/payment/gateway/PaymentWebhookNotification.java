package com.searchjob.payment.gateway;

import java.math.BigDecimal;

public record PaymentWebhookNotification(
        Long orderCode,
        BigDecimal amount,
        String providerTransactionId,
        String providerOrderId,
        boolean successful
) {
}
