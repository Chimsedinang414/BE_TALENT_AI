package com.searchjob.payment.domain.model;

import java.math.BigDecimal;

/** Value object carrying parameters required to create a payment link at a provider. */
public record PaymentLinkCommand(
        Long orderCode,
        BigDecimal amount,
        String description,
        String returnUrl,
        String cancelUrl
) {
}
