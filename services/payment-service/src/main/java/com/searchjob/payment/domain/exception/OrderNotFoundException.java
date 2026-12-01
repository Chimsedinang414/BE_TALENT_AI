package com.searchjob.payment.domain.exception;

/** Raised when a requested payment order does not exist. */
public class OrderNotFoundException extends PaymentException {
    public OrderNotFoundException(String message) {
        super("ORDER_NOT_FOUND", message);
    }
}
