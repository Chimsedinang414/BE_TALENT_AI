package com.searchjob.notification.exception;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(description = "Cấu trúc phản hồi lỗi chuẩn của hệ thống")
public record ErrorResponse(
        @Schema(description = "Thông tin chi tiết lỗi")
        ErrorDetail error
) {
    public ErrorResponse(String code, String message) {
        this(new ErrorDetail(code, message, Instant.now(), null));
    }

    public ErrorResponse(String code, String message, List<FieldErrorDetail> fieldErrors) {
        this(new ErrorDetail(code, message, Instant.now(), fieldErrors));
    }

    public record ErrorDetail(
            @Schema(description = "Mã lỗi chuẩn", example = "VALIDATION_FAILED")
            String code,

            @Schema(description = "Mô tả lỗi thân thiện", example = "Dữ liệu đầu vào không hợp lệ")
            String message,

            @Schema(description = "Thời gian xảy ra lỗi (ISO-8601 UTC)")
            Instant timestamp,

            @Schema(description = "Danh sách chi tiết lỗi theo từng trường (nếu có)")
            List<FieldErrorDetail> fieldErrors
    ) {}

    public record FieldErrorDetail(
            String field,
            String code,
            String message
    ) {}
}

