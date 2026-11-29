package com.searchjob.payment.domain.model;

/** Lifecycle statuses of a payment order. */
public enum OrderStatus {
    CREATED,
    PENDING,
    PAID,
    FAILED,
    CANCELLED,
    EXPIRED,
    REFUND_PENDING,
    REFUNDED
}
