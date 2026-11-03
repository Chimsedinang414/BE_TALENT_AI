package com.searchjob.subscription.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Hạn mức và số lượng đã sử dụng của một tính năng")
public record QuotaInfo(
        @Schema(description = "Giới hạn tối đa (số hoặc UNLIMITED)", example = "10")
        Object limit,

        @Schema(description = "Số lượng đã sử dụng trong chu kỳ", example = "3")
        int used,

        @Schema(description = "Số lượng còn lại có thể sử dụng", example = "7")
        Object remaining
) {
}

