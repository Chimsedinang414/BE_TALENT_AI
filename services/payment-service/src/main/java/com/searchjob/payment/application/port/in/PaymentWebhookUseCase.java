package com.searchjob.payment.application.port.in;

import com.searchjob.payment.gateway.PaymentWebhookNotification;

/** Inbound port used by payment-provider webhook adapters. */
public interface PaymentWebhookUseCase {
    void processVietQrWebhook(String rawPayload, String headersJson, String ipAddress);
    void processWebhook(String provider, String rawPayload, String headersJson, String ipAddress);
    void processTrustedNotification(String provider, PaymentWebhookNotification notification, String rawPayload);
}
