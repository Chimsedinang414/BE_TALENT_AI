package com.searchjob.profile.adapter.in.web.exception;

import com.searchjob.profile.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.profile.domain.exception.InvalidProfileInputException;
import com.searchjob.profile.domain.exception.MediaStorageException;
import com.searchjob.profile.domain.exception.MediaStorageUnavailableException;
import com.searchjob.profile.domain.exception.ResourceNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Web exception adapter translating domain and validation exceptions into standard {@link ErrorResponse} bodies. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> validation(MethodArgumentNotValidException ex) {
        List<ErrorResponse.FieldError> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new ErrorResponse.FieldError(error.getField(), "VALIDATION_FAILED", error.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest().body(ErrorResponse.of("VALIDATION_FAILED", "Request validation failed", fields));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> fileTooLarge() {
        return ResponseEntity.badRequest().body(ErrorResponse.of("FILE_TOO_LARGE", "CV file must not exceed 5 MB", null));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> notFound(ResourceNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ErrorResponse.of(ex.getErrorCode(), ex.getMessage(), null));
    }

    @ExceptionHandler(InvalidProfileInputException.class)
    public ResponseEntity<ErrorResponse> invalidInput(InvalidProfileInputException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.of(ex.getErrorCode(), ex.getMessage(), null));
    }

    @ExceptionHandler(MediaStorageUnavailableException.class)
    public ResponseEntity<ErrorResponse> storageUnavailable(MediaStorageUnavailableException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.of(ex.getErrorCode(), ex.getMessage(), null));
    }

    @ExceptionHandler(MediaStorageException.class)
    public ResponseEntity<ErrorResponse> storageError(MediaStorageException ex) {
        HttpStatus status = ex.isBadGateway() ? HttpStatus.BAD_GATEWAY : HttpStatus.INTERNAL_SERVER_ERROR;
        return ResponseEntity.status(status)
                .body(ErrorResponse.of(ex.getErrorCode(), ex.getMessage(), null));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> status(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        String code = status == HttpStatus.NOT_FOUND ? "PROFILE_NOT_FOUND"
                : status == HttpStatus.BAD_REQUEST ? "VALIDATION_FAILED"
                : status.is5xxServerError() ? "INTERNAL_SERVER_ERROR" : status.name();
        String message = ex.getReason() == null ? status.getReasonPhrase() : ex.getReason();
        return ResponseEntity.status(status).body(ErrorResponse.of(code, message, null));
    }
}
