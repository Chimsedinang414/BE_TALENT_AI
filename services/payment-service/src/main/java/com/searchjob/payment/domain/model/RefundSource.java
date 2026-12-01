package com.searchjob.payment.domain.model;

/** Origin that initiated a refund workflow. */
public enum RefundSource {
    ADMIN_API,
    SAGA_COMPENSATION
}
