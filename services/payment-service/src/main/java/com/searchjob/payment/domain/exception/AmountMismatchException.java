package com.searchjob.payment.domain.exception;

/** Raised when webhook payment amount does not match the local order amount. */
public class AmountMismatchException extends PaymentException {
    public AmountMismatchException(String message) {
        super("AMOUNT_MISMATCH", message);
    }
}
