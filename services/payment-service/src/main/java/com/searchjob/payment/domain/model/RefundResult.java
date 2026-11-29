package com.searchjob.payment.domain.model;

/** Result returned by a payment gateway adapter after requesting a refund. */
public record RefundResult(
        boolean success,
        boolean manualActionRequired,
        String providerRefundId,
        String status,
        String message,
        String rawResponse
) {
    public static RefundResult completed(String providerRefundId, String message, String rawResponse) {
        return new RefundResult(true, false, providerRefundId, "COMPLETED", message, rawResponse);
    }

    public static RefundResult pendingProvider(String providerRefundId, String message, String rawResponse) {
        return new RefundResult(false, false, providerRefundId, "PENDING", message, rawResponse);
    }

    public static RefundResult manualRequired(String providerRefundId, String message) {
        return new RefundResult(false, true, providerRefundId, "MANUAL_REQUIRED", message, "{}");
    }
}
