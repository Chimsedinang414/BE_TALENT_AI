package com.searchjob.payment.gateway;

import java.math.BigDecimal;

public record RefundCommand(
        Long orderCode,
        String providerTransactionId,
        String providerOrderId,
        BigDecimal amount,
        String reason,
        String refundReference
) {}
