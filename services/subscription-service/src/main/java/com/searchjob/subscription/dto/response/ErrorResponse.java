package com.searchjob.subscription.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "Chuẩn phản hồi lỗi của hệ thống TalentAI")
public record ErrorResponse(
        @Schema(description = "Chi tiết lỗi")
        ErrorDetail error
) {
    public record ErrorDetail(
            @Schema(description = "Mã lỗi nghiệp vụ chuẩn", example = "QUOTA_EXCEEDED")
            String code,

            @Schema(description = "Thông điệp mô tả lỗi", example = "Bạn đã dùng hết hạn mức đăng tin của gói")
            String message,

            @Schema(description = "Thời điểm xảy ra lỗi (UTC ISO-8601)")
            Instant timestamp,

            @JsonInclude(JsonInclude.Include.NON_EMPTY)
            @Schema(description = "Danh sách chi tiết lỗi theo từng trường validation")
            List<FieldError> fieldErrors
    ) {}

    public record FieldError(
            @Schema(description = "Tên trường vi phạm", example = "featureKey")
            String field,

            @Schema(description = "Mã lỗi trường", example = "NOT_BLANK")
            String code,

            @Schema(description = "Mô tả lỗi vi phạm", example = "featureKey is required")
            String message
    ) {}

    public static ErrorResponse of(String code, String message) {
        return new ErrorResponse(new ErrorDetail(code, message, Instant.now(), null));
    }

    public static ErrorResponse of(String code, String message, List<FieldError> fieldErrors) {
        return new ErrorResponse(new ErrorDetail(code, message, Instant.now(), fieldErrors));
    }
}

