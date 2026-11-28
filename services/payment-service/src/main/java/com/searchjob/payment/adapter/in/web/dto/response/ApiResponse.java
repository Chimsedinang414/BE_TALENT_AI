package com.searchjob.payment.adapter.in.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Wrapper phản hồi chuẩn")
public record ApiResponse<T>(
        @Schema(description = "Trạng thái thành công", example = "true")
        boolean success,
        @Schema(description = "Thông báo kết quả", example = "Success")
        String message,
        @Schema(description = "Dữ liệu trả về")
        T data
) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, "Success", data);
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(true, message, data);
    }
}
