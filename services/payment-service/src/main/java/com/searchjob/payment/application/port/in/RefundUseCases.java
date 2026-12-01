package com.searchjob.payment.application.port.in;

import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.RefundStatus;

import java.util.List;
import java.util.UUID;

/** Inbound port for manual/automated order refunds and Saga failure compensation. */
public interface RefundUseCases {

    Refund refundOrderByAdmin(RefundOrderCommand command);

    Refund completeManualRefund(CompleteManualRefundCommand command);

    void compensateFailedSubscription(UUID orderId, Long orderCode, String reason);

    List<Refund> getOrderRefunds(UUID orderId);

    PagedResult<Refund> getRefundsForAdmin(RefundStatus status, PageQuery pageQuery);
}
