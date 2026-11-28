package com.searchjob.payment.application.port.in;

import java.util.UUID;

/** Command carrying bank/manual transfer details to finalize a REFUND_PENDING order. */
public record CompleteManualRefundCommand(
        UUID orderId,
        UUID adminId,
        String providerRefundId,
        String note
) {
}
