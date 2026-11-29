package com.searchjob.payment.domain.exception;

/** Raised when an incoming webhook violates IP allowlist or network security policy. */
public class WebhookSecurityException extends PaymentException {
    public WebhookSecurityException(String message) {
        super("WEBHOOK_FORBIDDEN", message);
    }
}
