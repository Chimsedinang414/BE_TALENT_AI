package com.searchjob.payment.exception;

public class InvalidOrderStateException extends PaymentException {
    public InvalidOrderStateException(String message) {
        super("INVALID_ORDER_STATE", message);
    }
}

