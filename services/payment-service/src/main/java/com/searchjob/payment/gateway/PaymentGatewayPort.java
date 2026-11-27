package com.searchjob.payment.gateway;

public interface PaymentGatewayPort {

    PaymentLinkResult createPaymentLink(PaymentLinkCommand command);

    PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload);

    PaymentLinkResult getPaymentLinkInfo(Long orderCode);

    default PaymentLinkResult getPaymentLinkInfo(Long orderCode, String providerOrderId) {
        return getPaymentLinkInfo(orderCode);
    }

    boolean cancelPaymentLink(Long orderCode, String cancellationReason);

    default RefundResult refundPayment(RefundCommand command) {
        return RefundResult.manualRequired(
                "MANUAL-" + command.orderCode(),
                "Provider " + getProviderName() + " requires manual refund confirmation"
        );
    }

    String getProviderName();
}
