package com.searchjob.payment.exception;

public class DuplicateTransactionException extends PaymentException {
    public DuplicateTransactionException(String message) {
        super("DUPLICATE_TRANSACTION", message);
    }
}

