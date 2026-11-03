package com.searchjob.payment.dto.request;

public record PayOSWebhookPayload(
        String code,
        String desc,
        PayOSWebhookData data,
        String signature
) {
}

