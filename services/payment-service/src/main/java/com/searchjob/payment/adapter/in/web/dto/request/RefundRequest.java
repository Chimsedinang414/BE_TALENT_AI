package com.searchjob.payment.adapter.in.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Yêu cầu hoàn tiền đơn hàng từ Admin")
public record RefundRequest(
        @Positive(message = "amount must be greater than 0")
        @Schema(description = "Số tiền hoàn (VND). Bỏ trống để hoàn toàn bộ giá trị đơn hàng.", example = "499000")
        BigDecimal amount,

        @NotBlank(message = "reason is required")
        @Size(max = 500, message = "reason must not exceed 500 characters")
        @Schema(description = "Lý do hoàn tiền", example = "Lỗi kích hoạt gói dịch vụ sau thanh toán")
        String reason
) {}
