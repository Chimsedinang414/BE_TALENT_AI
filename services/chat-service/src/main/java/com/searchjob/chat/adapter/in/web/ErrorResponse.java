package com.searchjob.chat.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

/**
 * Standard TalentAI error envelope matching {@code contracts/openapi.yaml}.
 */
@Schema(description = "Cấu trúc phản hồi lỗi chuẩn của TalentAI")
public record ErrorResponse(ErrorDetail error) {

    public ErrorResponse(String code, String message) {
        this(new ErrorDetail(code, message, Instant.now(), null));
    }

    public ErrorResponse(String code, String message, List<FieldErrorDetail> fieldErrors) {
        this(new ErrorDetail(code, message, Instant.now(), fieldErrors));
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ErrorDetail(
            String code,
            String message,
            Instant timestamp,
            List<FieldErrorDetail> fieldErrors
    ) {}

    public record FieldErrorDetail(
            String field,
            String code,
            String message
    ) {}
}
