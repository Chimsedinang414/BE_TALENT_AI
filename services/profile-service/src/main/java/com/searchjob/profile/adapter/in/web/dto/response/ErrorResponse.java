package com.searchjob.profile.adapter.in.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "Cấu trúc phản hồi lỗi chuẩn của hệ thống")
public record ErrorResponse(
        @Schema(description = "Chi tiết thông tin lỗi")
        Error error
) {
    public static ErrorResponse of(String code, String message, List<FieldError> fieldErrors) {
        return new ErrorResponse(new Error(code, message, Instant.now(), fieldErrors));
    }

    @Schema(description = "Nội dung chi tiết của lỗi")
    public record Error(
            @Schema(description = "Mã lỗi nghiệp vụ chuẩn (ví dụ: VALIDATION_FAILED, FILE_TOO_LARGE, PROFILE_NOT_FOUND)", example = "VALIDATION_FAILED")
            String code,

            @Schema(description = "Thông điệp mô tả lỗi", example = "Dữ liệu đầu vào không hợp lệ")
            String message,

            @Schema(description = "Thời điểm xảy ra lỗi (ISO-8601 UTC)", example = "2026-10-28T00:00:00Z")
            Instant timestamp,

            @Schema(description = "Danh sách chi tiết lỗi trên từng trường dữ liệu (nếu có)")
            List<FieldError> fieldErrors
    ) {}

    @Schema(description = "Chi tiết lỗi trên từng trường dữ liệu đầu vào")
    public record FieldError(
            @Schema(description = "Tên trường gặp lỗi", example = "school")
            String field,

            @Schema(description = "Mã lỗi trên trường", example = "VALIDATION_FAILED")
            String code,

            @Schema(description = "Thông báo lỗi cụ thể", example = "must not be blank")
            String message
    ) {}
}
