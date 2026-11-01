package com.searchjob.payment.gateway;

import java.math.BigDecimal;

public record PaymentLinkCommand(
        Long orderCode,
        BigDecimal amount,
        String description,
        String returnUrl,
        String cancelUrl
) {
}

