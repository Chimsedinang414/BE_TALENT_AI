package com.searchjob.payment.domain.exception;

/** Raised when an authenticated user attempts to access or mutate another user's order. */
public class UnauthorizedOrderAccessException extends PaymentException {
    public UnauthorizedOrderAccessException(String message) {
        super("FORBIDDEN", message);
    }
}
