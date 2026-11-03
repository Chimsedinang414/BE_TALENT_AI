package com.searchjob.payment.exception;

public class PaymentGatewayException extends PaymentException {
    public PaymentGatewayException(String message) {
        super("PAYMENT_GATEWAY_ERROR", message);
    }

    public PaymentGatewayException(String message, Throwable cause) {
        super("PAYMENT_GATEWAY_ERROR", message, cause);
    }
}

