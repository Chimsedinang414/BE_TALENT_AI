package com.searchjob.jobpostingservice.presentation.rest.exception;

import org.springframework.http.ResponseEntity;
import com.searchjob.jobpostingservice.application.exception.JobException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.time.Instant;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {
    public record FieldError(String field, String code, String message) {}
    public record ErrorDetail(String code, String message, Instant timestamp, List<FieldError> fieldErrors) {}
    public record ErrorResponse(ErrorDetail error) {}

    private ResponseEntity<ErrorResponse> error(int status, String code, String message, List<FieldError> fields) {
        return ResponseEntity.status(status).body(new ErrorResponse(new ErrorDetail(code, message, Instant.now(), fields)));
    }
    @ExceptionHandler(JobException.class)
    ResponseEntity<ErrorResponse> business(JobException exception) {
        var fields = exception.getField() == null ? List.<FieldError>of() : List.of(new FieldError(exception.getField(), exception.getCode(), exception.getMessage()));
        int status = switch (exception.getType()) {
            case INVALID_INPUT -> 400;
            case UNAUTHENTICATED -> 401;
            case FORBIDDEN -> 403;
            case NOT_FOUND -> 404;
            case CONFLICT -> 409;
            case PRECONDITION -> 412;
            case UNAVAILABLE -> 503;
        };
        return error(status, exception.getCode(), exception.getMessage(), fields);
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> validation(MethodArgumentNotValidException exception) {
        var fields = exception.getBindingResult().getFieldErrors().stream()
                .map(e -> new FieldError(e.getField(), "VALIDATION_FAILED", e.getDefaultMessage())).toList();
        return error(400, "VALIDATION_FAILED", "Invalid request data", fields);
    }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> malformed() {
        return error(400, "VALIDATION_FAILED", "Invalid JSON, enum or field type", List.of());
    }
    @ExceptionHandler({DataIntegrityViolationException.class, ObjectOptimisticLockingFailureException.class})
    ResponseEntity<ErrorResponse> conflict() {
        return error(409, "CONFLICT", "Data changed or violates a database constraint", List.of());
    }
    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.bind.MissingRequestHeaderException.class,
            org.springframework.web.method.annotation.HandlerMethodValidationException.class,
            jakarta.validation.ConstraintViolationException.class})
    ResponseEntity<ErrorResponse> invalidParameter() {
        return error(400, "VALIDATION_FAILED", "Invalid or missing query parameter", List.of());
    }
}
