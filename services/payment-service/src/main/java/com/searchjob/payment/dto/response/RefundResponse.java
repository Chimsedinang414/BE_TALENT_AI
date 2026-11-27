package com.searchjob.payment.dto.response;

import com.searchjob.payment.entity.Refund;
import com.searchjob.payment.entity.RefundSource;
import com.searchjob.payment.entity.RefundStatus;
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
                refund.getOrder() != null ? refund.getOrder().getId() : null,
                refund.getOrder() != null ? refund.getOrder().getOrderCode() : null,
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
