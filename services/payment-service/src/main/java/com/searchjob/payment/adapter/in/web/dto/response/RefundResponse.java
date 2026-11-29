package com.searchjob.payment.adapter.in.web.dto.response;

import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.RefundSource;
import com.searchjob.payment.domain.model.RefundStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Thông tin yêu cầu và kết quả hoàn tiền")
public record RefundResponse(
        UUID refundId,
        UUID orderId,
        Long orderCode,
        UUID userId,
        UUID initiatedBy,
        BigDecimal amount,
        String currency,
        String provider,
        String providerRefundId,
        String reason,
        RefundSource source,
        RefundStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static RefundResponse from(Refund refund) {
        return new RefundResponse(
                refund.getId(),
                refund.getOrderId(),
                refund.getOrderCode(),
                refund.getUserId(),
                refund.getInitiatedBy(),
                refund.getAmount(),
                refund.getCurrency(),
                refund.getProvider(),
                refund.getProviderRefundId(),
                refund.getReason(),
                refund.getSource(),
                refund.getStatus(),
                refund.getCreatedAt(),
                refund.getUpdatedAt()
        );
    }
}
