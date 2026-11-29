package com.searchjob.auth.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

public class ErrorResponse {

    private ErrorDetails error;

    public ErrorResponse() {}

    public ErrorResponse(ErrorDetails error) {
        this.error = error;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record FieldErrorItem(String field, String code, String message) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class ErrorDetails {
        @Schema(description = "Mã lỗi nghiệp vụ để client xử lý.", example = "VALIDATION_FAILED")
        private String code;
        @Schema(description = "Mô tả lỗi.", example = "Request validation failed")
        private String message;
        @Schema(description = "Chi tiết lỗi; với validation là object ánh xạ tên trường tới thông báo lỗi.", example = "{\"email\":\"Invalid email address format\"}")
        private Object details;
        @Schema(description = "Danh sách lỗi từng trường theo chuẩn hợp đồng TalentAI BFF.")
        private List<FieldErrorItem> fieldErrors;
        @Schema(description = "Thời điểm lỗi theo ISO 8601 UTC.", example = "2026-11-02T03:00:00Z")
        private Instant timestamp;

        public ErrorDetails() {}

        public ErrorDetails(String code, String message, Object details, Instant timestamp) {
            this(code, message, details, null, timestamp);
        }

        public ErrorDetails(String code, String message, Object details, List<FieldErrorItem> fieldErrors, Instant timestamp) {
            this.code = code;
            this.message = message;
            this.details = details;
            this.fieldErrors = fieldErrors;
            this.timestamp = timestamp;
        }

        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
        public Object getDetails() { return details; }
        public void setDetails(Object details) { this.details = details; }
        public List<FieldErrorItem> getFieldErrors() { return fieldErrors; }
        public void setFieldErrors(List<FieldErrorItem> fieldErrors) { this.fieldErrors = fieldErrors; }
        public Instant getTimestamp() { return timestamp; }
        public void setTimestamp(Instant timestamp) { this.timestamp = timestamp; }
    }

    public static ErrorResponse of(String code, String message, Object details) {
        ErrorDetails errorDetails = new ErrorDetails(code, message, details, null, Instant.now());
        return new ErrorResponse(errorDetails);
    }

    public static ErrorResponse validationFailed(String message, List<FieldErrorItem> fieldErrors) {
        ErrorDetails errorDetails = new ErrorDetails("VALIDATION_FAILED", message, null, fieldErrors, Instant.now());
        return new ErrorResponse(errorDetails);
    }

    public static ErrorResponse of(String code, String message) {
        return of(code, message, null);
    }

    public ErrorDetails getError() { return error; }
    public void setError(ErrorDetails error) { this.error = error; }
}
