package com.searchjob.payment.domain.exception;

/** Raised when an operation violates the current order lifecycle state or idempotency check. */
public class InvalidOrderStateException extends PaymentException {
    public InvalidOrderStateException(String message) {
        super("INVALID_ORDER_STATE", message);
    }
}
