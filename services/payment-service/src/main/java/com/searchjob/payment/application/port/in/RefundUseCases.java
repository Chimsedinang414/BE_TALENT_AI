package com.searchjob.payment.application.port.in;

import com.searchjob.payment.dto.request.CompleteManualRefundRequest;
import com.searchjob.payment.dto.request.RefundRequest;
import com.searchjob.payment.dto.response.RefundResponse;
import com.searchjob.payment.entity.RefundStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface RefundUseCases {
    RefundResponse refundOrderByAdmin(UUID orderId, UUID adminId, RefundRequest request);
    RefundResponse completeManualRefund(UUID orderId, UUID adminId, CompleteManualRefundRequest request);
    void compensateFailedSubscription(UUID orderId, Long orderCode, String reason);
    List<RefundResponse> getOrderRefunds(UUID orderId);
    Page<RefundResponse> getRefundsForAdmin(RefundStatus status, Pageable pageable);
}
