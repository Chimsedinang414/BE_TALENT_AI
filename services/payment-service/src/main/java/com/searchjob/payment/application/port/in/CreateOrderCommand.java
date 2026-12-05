package com.searchjob.payment.application.port.in;

import com.searchjob.payment.domain.model.ItemType;

import java.math.BigDecimal;
import java.util.UUID;

/** Command carrying validated parameters for creating a payment order. */
public record CreateOrderCommand(
        UUID userId,
        String userEmail,
        ItemType itemType,
        String itemId,
        BigDecimal amount,
        String description,
        String paymentMethod,
        String returnUrl,
        String cancelUrl,
        String idempotencyKey,
        boolean mobileClient
) {
    public CreateOrderCommand(UUID userId, String userEmail, ItemType itemType, String itemId, BigDecimal amount,
                              String description, String paymentMethod, String returnUrl,
                              String cancelUrl, String idempotencyKey) {
        this(userId, userEmail, itemType, itemId, amount, description, paymentMethod,
                returnUrl, cancelUrl, idempotencyKey, false);
    }

    public CreateOrderCommand(UUID userId, ItemType itemType, String itemId, BigDecimal amount,
                              String description, String paymentMethod, String returnUrl,
                              String cancelUrl, String idempotencyKey) {
        this(userId, null, itemType, itemId, amount, description, paymentMethod,
                returnUrl, cancelUrl, idempotencyKey, false);
    }
}
