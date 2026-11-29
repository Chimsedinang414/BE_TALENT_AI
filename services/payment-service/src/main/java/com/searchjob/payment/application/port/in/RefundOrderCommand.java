package com.searchjob.payment.application.port.in;

import java.math.BigDecimal;
import java.util.UUID;

/** Command carrying parameters to initiate an admin refund for an order. */
public record RefundOrderCommand(
        UUID orderId,
        UUID adminId,
        BigDecimal amount,
        String reason
) {
}
