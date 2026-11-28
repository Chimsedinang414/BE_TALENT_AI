package com.searchjob.payment.domain.exception;

/** Raised when an incoming payment provider webhook fails cryptographic signature verification. */
public class InvalidSignatureException extends PaymentException {
    public InvalidSignatureException(String message) {
        super("INVALID_WEBHOOK_SIGNATURE", message);
    }
}
