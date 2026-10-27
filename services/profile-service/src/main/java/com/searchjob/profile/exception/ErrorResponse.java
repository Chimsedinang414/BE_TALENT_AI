package com.searchjob.profile.exception;

import java.time.Instant;
import java.util.List;

public record ErrorResponse(Error error) {
    public static ErrorResponse of(String code, String message, List<FieldError> fieldErrors) {
        return new ErrorResponse(new Error(code, message, Instant.now(), fieldErrors));
    }
    public record Error(String code, String message, Instant timestamp, List<FieldError> fieldErrors) {}
    public record FieldError(String field, String code, String message) {}
}
