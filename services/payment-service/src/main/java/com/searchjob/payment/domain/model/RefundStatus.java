package com.searchjob.payment.domain.model;

/** Lifecycle statuses of a refund record. */
public enum RefundStatus {
    PENDING,
    COMPLETED,
    MANUAL_REQUIRED,
    FAILED
}
