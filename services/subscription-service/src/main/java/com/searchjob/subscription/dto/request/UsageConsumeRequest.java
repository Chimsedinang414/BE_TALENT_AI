package com.searchjob.subscription.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

@Schema(description = "Yêu cầu kiểm tra và trừ hạn mức sử dụng tính năng nội bộ")
public record UsageConsumeRequest(
        @NotNull(message = "userId is required")
        @Schema(description = "ID nhà tuyển dụng thực hiện thao tác", example = "d290f1ee-6c54-4b01-90e6-d701748f0851")
        UUID userId,

        @NotBlank(message = "featureKey is required")
        @Schema(description = "Mã tính năng cần trừ hạn mức", example = "MAX_POSTS")
        String featureKey,

        @Min(value = 1, message = "quantity must be at least 1")
        @Schema(description = "Số lượng muốn sử dụng", example = "1", defaultValue = "1")
        Integer quantity,

        @Schema(description = "Khóa idempotency cho thao tác nghiệp vụ, ví dụ jobId khi đăng tin")
        UUID referenceId
) {
    public int getEffectiveQuantity() {
        return quantity != null && quantity > 0 ? quantity : 1;
    }
}

