package com.searchjob.payment.application.port.out;

import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.RefundSource;
import com.searchjob.payment.domain.model.RefundStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound persistence port for refund records. */
public interface RefundPersistencePort {

    Refund saveRefund(Refund refund);

    Optional<Refund> findRefundById(UUID id);

    List<Refund> findRefundsByOrderId(UUID orderId);

    Optional<Refund> findLatestRefundByOrderId(UUID orderId);

    boolean existsRefundByOrderIdAndSource(UUID orderId, RefundSource source);

    PagedResult<Refund> findAllRefunds(RefundStatus status, PageQuery pageQuery);
}
