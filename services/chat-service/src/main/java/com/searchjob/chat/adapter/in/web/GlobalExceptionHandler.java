package com.searchjob.chat.adapter.in.web;

import com.searchjob.chat.domain.exception.ChatDomainException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.Locale;

/**
 * Centralized REST exception translator returning standardized TalentAI error responses.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ChatDomainException.class)
    public ResponseEntity<ErrorResponse> handleDomainException(ChatDomainException ex) {
        return ResponseEntity
                .status(ex.errorCode().httpStatus())
                .body(new ErrorResponse(ex.errorCode().code(), ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<ErrorResponse.FieldErrorDetail> details = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("VALIDATION_FAILED", "Dữ liệu đầu vào không hợp lệ", details));
    }

    @ExceptionHandler({ConstraintViolationException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ErrorResponse> handleBadInput(Exception ex) {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("VALIDATION_FAILED", "Dữ liệu đầu vào không hợp lệ"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        log.error("event=chat_unhandled_error type={} message={}", ex.getClass().getSimpleName(), ex.getMessage(), ex);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("INTERNAL_SERVER_ERROR", "Lỗi hệ thống, vui lòng thử lại sau"));
    }

    private ErrorResponse.FieldErrorDetail toFieldError(FieldError err) {
        return new ErrorResponse.FieldErrorDetail(
                err.getField(),
                "INVALID_" + err.getField().toUpperCase(Locale.ROOT),
                err.getDefaultMessage() != null ? err.getDefaultMessage() : "Giá trị không hợp lệ");
    }
}
