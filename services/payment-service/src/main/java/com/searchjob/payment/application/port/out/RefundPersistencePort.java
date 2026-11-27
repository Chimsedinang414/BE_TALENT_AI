package com.searchjob.payment.application.port.out;

import com.searchjob.payment.entity.Refund;
import com.searchjob.payment.entity.RefundSource;
import com.searchjob.payment.entity.RefundStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RefundPersistencePort {
    Refund saveRefund(Refund refund);
    Optional<Refund> findRefundById(UUID id);
    List<Refund> findRefundsByOrderId(UUID orderId);
    Optional<Refund> findLatestRefundByOrderId(UUID orderId);
    boolean existsRefundByOrderIdAndSource(UUID orderId, RefundSource source);
    Page<Refund> findAllRefunds(RefundStatus status, Pageable pageable);
}
