package com.searchjob.payment.exception;

public class OrderNotFoundException extends PaymentException {
    public OrderNotFoundException(String message) {
        super("ORDER_NOT_FOUND", message);
    }
}

