package com.searchjob.payment.application.port.in;

import com.searchjob.payment.domain.model.PaymentWebhookNotification;

/** Inbound port for verifying and processing payment provider webhook callbacks. */
public interface PaymentWebhookUseCase {

    void processVietQrWebhook(String rawPayload, String headersJson, String ipAddress);

    void processWebhook(String provider, String rawPayload, String headersJson, String ipAddress);

    void processTrustedNotification(String provider, PaymentWebhookNotification notification, String rawPayload);
}
