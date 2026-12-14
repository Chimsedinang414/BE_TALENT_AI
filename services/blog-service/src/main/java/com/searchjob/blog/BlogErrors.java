package com.searchjob.blog;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice
class BlogErrors {
    @ExceptionHandler(BlogException.class)
    ResponseEntity<Envelope> businessError(BlogException exception) {
        return ResponseEntity.status(exception.status).body(error(exception.code, exception.getMessage()));
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<Envelope> versionConflict() {
        return businessError(BlogException.conflict("VERSION_CONFLICT", "Reload the resource and retry."));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Envelope> requestValidation(MethodArgumentNotValidException exception) {
        var fields = exception.getBindingResult().getFieldErrors().stream()
                .map(field -> new FieldError(field.getField(), "VALIDATION_FAILED", field.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest().body(new Envelope(
                new Detail("VALIDATION_FAILED", "Request validation failed.", Instant.now(), fields)));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HandlerMethodValidationException.class,
        MethodArgumentTypeMismatchException.class, MissingServletRequestPartException.class})
    ResponseEntity<Envelope> invalidRequest() {
        return businessError(BlogException.invalid("Invalid request data."));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Envelope> uploadTooLarge() {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(error("FILE_TOO_LARGE", "The image exceeds the allowed upload size."));
    }

    static Envelope error(String code, String message) {
        return new Envelope(new Detail(code, message, Instant.now(), null));
    }

    record Envelope(Detail error) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Detail(String code, String message, Instant timestamp, List<FieldError> fieldErrors) {}

    record FieldError(String field, String code, String message) {}
}
