package com.searchjob.subscription.application.port.in;

import java.math.BigDecimal;
import java.util.UUID;

public record RecordFailedActivationCommand(
        UUID orderId,
        Long orderCode,
        UUID userId,
        String itemType,
        String itemId,
        BigDecimal amount,
        String currency,
        String paymentProvider,
        String errorCode,
        String errorMessage,
        String rawPayload
) {}
