package com.searchjob.auth.adapter.in.web.exception;

import com.searchjob.auth.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.auth.domain.exception.AuthException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.HashMap;
import java.util.Map;

/** Web exception adapter translating domain and validation exceptions into standard {@link ErrorResponse} bodies. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AuthException.class)
    public ResponseEntity<ErrorResponse> handleAuthException(AuthException ex) {
        HttpStatus httpStatus = HttpStatus.valueOf(ex.getStatus().code());
        if (ex.getStatus().isServerError()) {
            log.error("[Auth Server Error] [{}] {}", ex.getErrorCode(), ex.getMessage(), ex);
        } else {
            log.warn("[Auth Client Error] [{}] {}", ex.getErrorCode(), ex.getMessage());
        }

        ErrorResponse response = ErrorResponse.of(ex.getErrorCode(), ex.getMessage(), ex.getDetails());
        return ResponseEntity.status(httpStatus).body(response);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException ex) {
        var fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new ErrorResponse.FieldErrorItem(
                        error.getField(),
                        "INVALID_" + error.getField().toUpperCase(),
                        error.getDefaultMessage()))
                .toList();

        log.warn("[Validation Error] Input validation failed: {}", fieldErrors);
        ErrorResponse response = ErrorResponse.validationFailed("Dữ liệu đầu vào không hợp lệ", fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDeniedException(AccessDeniedException ex) {
        log.warn("[Access Denied] User does not have required permissions: {}", ex.getMessage());
        ErrorResponse response = ErrorResponse.of("FORBIDDEN", "Insufficient permissions");
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthenticationException(AuthenticationException ex) {
        log.warn("[Unauthorized] Authentication failed: {}", ex.getMessage());
        ErrorResponse response = ErrorResponse.of("UNAUTHORIZED", "Authentication required");
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex) {
        log.error("[Internal Server Error] Unexpected error occurred", ex);
        ErrorResponse response = ErrorResponse.of("INTERNAL_SERVER_ERROR", "An unexpected error occurred");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }
}
