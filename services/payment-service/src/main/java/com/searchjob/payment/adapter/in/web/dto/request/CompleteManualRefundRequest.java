package com.searchjob.payment.adapter.in.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Xác nhận đã chuyển khoản hoàn tiền thủ công cho đơn hàng REFUND_PENDING (ví dụ VietQR)")
public record CompleteManualRefundRequest(
        @NotBlank(message = "providerRefundId is required")
        @Size(max = 150, message = "providerRefundId must not exceed 150 characters")
        @Schema(description = "Mã tham chiếu / mã giao dịch chuyển khoản hoàn tiền của ngân hàng", example = "FT26331000123")
        String providerRefundId,

        @Size(max = 500, message = "note must not exceed 500 characters")
        @Schema(description = "Ghi chú đối soát của Admin/Kế toán", example = "Đã chuyển khoản hoàn lại cho khách qua VietQR")
        String note
) {}
