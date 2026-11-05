package com.searchjob.payment.exception;

public class InvalidSignatureException extends PaymentException {
    public InvalidSignatureException(String message) {
        super("INVALID_WEBHOOK_SIGNATURE", message);
    }
}

