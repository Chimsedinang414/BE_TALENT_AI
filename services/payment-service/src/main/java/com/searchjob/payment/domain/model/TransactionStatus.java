package com.searchjob.payment.domain.model;

/** Execution statuses of a payment provider transaction. */
public enum TransactionStatus {
    SUCCESS,
    FAILED,
    PENDING,
    REFUNDED
}
