package com.searchjob.profile.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/**
 * Standardized un-enveloped error response for CV Editor endpoints.
 */
public record CvErrorResponse(Error error) {

    public static CvErrorResponse of(String code, String message, Object details, List<FieldError> fieldErrors) {
        List<FieldError> normalizedFields = (fieldErrors == null || fieldErrors.isEmpty()) ? null : List.copyOf(fieldErrors);
        return new CvErrorResponse(new Error(code, message, Instant.now(), details, normalizedFields));
    }

    /**
     * Error payload body.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Error(
            String code,
            String message,
            @JsonFormat(shape = JsonFormat.Shape.STRING, timezone = "UTC")
            Instant timestamp,
            Object details,
            List<FieldError> fieldErrors
    ) {
    }

    /**
     * Field-level validation error detail.
     */
    public record FieldError(
            String field,
            String code,
            String message
    ) {
    }
}
