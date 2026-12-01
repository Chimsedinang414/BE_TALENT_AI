package com.searchjob.payment.domain.exception;

/** Raised when a duplicate provider transaction is detected. */
public class DuplicateTransactionException extends PaymentException {
    public DuplicateTransactionException(String message) {
        super("DUPLICATE_TRANSACTION", message);
    }
}
