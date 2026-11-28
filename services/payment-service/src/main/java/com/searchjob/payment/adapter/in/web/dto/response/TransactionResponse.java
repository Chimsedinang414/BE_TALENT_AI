package com.searchjob.payment.adapter.in.web.dto.response;

import com.searchjob.payment.domain.model.Transaction;
import com.searchjob.payment.domain.model.TransactionStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Thông tin chi tiết giao dịch cổng thanh toán")
public record TransactionResponse(
        @Schema(description = "ID giao dịch nội bộ")
        UUID id,

        @Schema(description = "ID đơn hàng")
        UUID orderId,

        @Schema(description = "Cổng thanh toán (MOMO, ZALOPAY, VIETQR, CASSO)", example = "MOMO")
        String provider,

        @Schema(description = "Mã giao dịch phía cổng thanh toán", example = "MOMO123456789")
        String providerTxnId,

        @Schema(description = "Mã đơn hàng phía cổng", example = "ORD-12345")
        String providerOrderId,

        @Schema(description = "Số tiền giao dịch", example = "499000.00")
        BigDecimal amount,

        @Schema(description = "Loại tiền tệ", example = "VND")
        String currency,

        @Schema(description = "Trạng thái giao dịch", example = "SUCCESS")
        TransactionStatus status,

        @Schema(description = "Thời gian tạo giao dịch")
        Instant createdAt
) {
    public static TransactionResponse from(Transaction tx) {
        return new TransactionResponse(
                tx.getId(),
                tx.getOrderId(),
                tx.getProvider(),
                tx.getProviderTxnId(),
                tx.getProviderOrderId(),
                tx.getAmount(),
                tx.getCurrency(),
                tx.getStatus(),
                tx.getCreatedAt()
        );
    }
}
