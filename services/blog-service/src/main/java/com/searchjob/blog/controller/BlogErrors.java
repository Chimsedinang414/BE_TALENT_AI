package com.searchjob.blog.controller;

import static com.searchjob.blog.controller.dto.BlogErrorResponse.error;

import com.searchjob.blog.controller.dto.BlogErrorResponse.Detail;
import com.searchjob.blog.controller.dto.BlogErrorResponse.Envelope;
import com.searchjob.blog.controller.dto.BlogErrorResponse.FieldError;
import com.searchjob.blog.exception.BlogException;
import java.time.Instant;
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
        HttpStatus status = switch (exception.kind()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case UPSTREAM_FAILURE -> HttpStatus.BAD_GATEWAY;
        };
        return ResponseEntity.status(status).body(error(exception.code(), exception.getMessage()));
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
}
