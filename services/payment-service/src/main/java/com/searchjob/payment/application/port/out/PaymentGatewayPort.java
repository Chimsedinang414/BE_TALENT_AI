package com.searchjob.payment.application.port.out;

import com.searchjob.payment.domain.model.PaymentLinkCommand;
import com.searchjob.payment.domain.model.PaymentLinkResult;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import com.searchjob.payment.domain.model.RefundCommand;
import com.searchjob.payment.domain.model.RefundResult;

/** Outbound port abstracting external payment service provider (PSP) integrations. */
public interface PaymentGatewayPort {

    PaymentLinkResult createPaymentLink(PaymentLinkCommand command);

    PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload);

    default PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload, String headersJson) {
        return parseAndVerifyWebhook(rawPayload);
    }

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
