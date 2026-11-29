package com.searchjob.payment.domain.exception;

/** Raised when an external payment gateway call fails or returns an invalid response. */
public class PaymentGatewayException extends PaymentException {
    public PaymentGatewayException(String message) {
        super("PAYMENT_GATEWAY_ERROR", message);
    }

    public PaymentGatewayException(String message, Throwable cause) {
        super("PAYMENT_GATEWAY_ERROR", message, cause);
    }
}
