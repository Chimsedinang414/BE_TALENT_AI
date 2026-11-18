package com.searchjob.subscription.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Kết quả kiểm tra và trừ hạn mức")
public record UsageConsumeResponse(
        @Schema(description = "Được phép sử dụng hay không", example = "true")
        boolean allowed,

        @Schema(description = "Mã tính năng", example = "MAX_POSTS")
        String featureKey,

        @Schema(description = "Số lượng đã sử dụng sau khi trừ", example = "4")
        int currentUsage,

        @Schema(description = "Giới hạn tối đa của gói (-1 nếu không giới hạn)", example = "10")
        int limit,

        @Schema(description = "Số lượng còn lại có thể sử dụng (-1 nếu không giới hạn)", example = "6")
        int remaining
) {
}

