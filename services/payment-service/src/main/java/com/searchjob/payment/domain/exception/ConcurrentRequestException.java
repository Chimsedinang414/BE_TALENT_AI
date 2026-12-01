package com.searchjob.payment.domain.exception;

/** Raised when a concurrent duplicate request is already holding the same Idempotency-Key. */
public class ConcurrentRequestException extends PaymentException {
    public ConcurrentRequestException(String message) {
        super("CONCURRENT_IDEMPOTENT_REQUEST", message);
    }
}
