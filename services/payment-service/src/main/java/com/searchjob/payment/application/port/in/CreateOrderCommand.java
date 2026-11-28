package com.searchjob.payment.application.port.in;

import com.searchjob.payment.domain.model.ItemType;

import java.math.BigDecimal;
import java.util.UUID;

/** Command carrying validated parameters for creating a payment order. */
public record CreateOrderCommand(
        UUID userId,
        ItemType itemType,
        String itemId,
        BigDecimal amount,
        String description,
        String paymentMethod,
        String returnUrl,
        String cancelUrl,
        String idempotencyKey
) {
}
