package com.searchjob.payment.dto.response;

import java.time.Instant;
import java.util.List;

public record ErrorResponse(ErrorDetails error) {

    public record FieldError(String field, String code, String message) {
    }

    public record ErrorDetails(
            String code,
            String message,
            Instant timestamp,
            List<FieldError> fieldErrors
    ) {
    }

    public static ErrorResponse of(String code, String message) {
        return of(code, message, List.of());
    }

    public static ErrorResponse of(String code, String message, List<FieldError> fields) {
        return new ErrorResponse(new ErrorDetails(code, message, Instant.now(), fields != null ? fields : List.of()));
    }
}

