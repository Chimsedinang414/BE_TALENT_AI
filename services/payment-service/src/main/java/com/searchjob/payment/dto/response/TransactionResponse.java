package com.searchjob.payment.dto.response;

import com.searchjob.payment.entity.TransactionStatus;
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

        @Schema(description = "Cổng thanh toán (MOMO, ZALOPAY, VIETQR)", example = "MOMO")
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
) {}
