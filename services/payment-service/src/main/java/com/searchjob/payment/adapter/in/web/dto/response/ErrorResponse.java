package com.searchjob.payment.adapter.in.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "Cấu trúc phản hồi lỗi chuẩn của TalentAI")
public record ErrorResponse(
        @Schema(description = "Chi tiết lỗi")
        ErrorDetails error
) {

    @Schema(description = "Thông tin lỗi cụ thể theo từng trường dữ liệu")
    public record FieldError(
            @Schema(description = "Tên trường bị lỗi", example = "amount") String field,
            @Schema(description = "Mã lỗi validation", example = "VALIDATION_FAILED") String code,
            @Schema(description = "Thông điệp lỗi", example = "amount must be greater than 0") String message
    ) {
    }

    @Schema(description = "Nội dung chi tiết lỗi nghiệp vụ")
    public record ErrorDetails(
            @Schema(description = "Mã lỗi nghiệp vụ chuẩn", example = "ORDER_NOT_FOUND") String code,
            @Schema(description = "Mô tả lỗi", example = "Không tìm thấy đơn hàng") String message,
            @Schema(description = "Thời điểm phát sinh lỗi (ISO-8601 UTC)") Instant timestamp,
            @Schema(description = "Danh sách lỗi theo từng trường (nếu có)") List<FieldError> fieldErrors
    ) {
    }

    public static ErrorResponse of(String code, String message) {
        return of(code, message, List.of());
    }

    public static ErrorResponse of(String code, String message, List<FieldError> fields) {
        return new ErrorResponse(new ErrorDetails(code, message, Instant.now(), fields != null ? fields : List.of()));
    }
}
