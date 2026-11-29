package com.searchjob.application.interfaceadapter.controller.rest;

import com.searchjob.application.domain.ApplicationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import java.time.Instant;
import java.util.*;

@RestControllerAdvice
public class ApiErrors {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ApiErrors.class);
    public record FieldError(String field, String code, String message) {}
    public record Detail(String code, String message, Instant timestamp, List<FieldError> fieldErrors) {}
    public record ErrorBody(Detail error) {}
    public static ErrorBody body(String code, String message) { return new ErrorBody(new Detail(code, message, Instant.now(), List.of())); }
    @ExceptionHandler(ApplicationException.class)
    ResponseEntity<ErrorBody> business(ApplicationException e) { return ResponseEntity.status(com.searchjob.application.interfaceadapter.presenter.rest.FailurePresenter.status(e)).body(body(e.code(), e.getMessage())); }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorBody> validation(MethodArgumentNotValidException e) {
        return ResponseEntity.badRequest().body(new ErrorBody(new Detail("VALIDATION_FAILED", "Invalid request data", Instant.now(),
                e.getBindingResult().getFieldErrors().stream().map(f -> new FieldError(f.getField(), "VALIDATION_FAILED", f.getDefaultMessage())).toList())));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.method.annotation.HandlerMethodValidationException.class, jakarta.validation.ConstraintViolationException.class})
    ResponseEntity<ErrorBody> malformed() { return ResponseEntity.badRequest().body(body("VALIDATION_FAILED", "Invalid body or query parameter")); }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorBody> integrity(DataIntegrityViolationException e) {
        boolean duplicate = e.getMostSpecificCause().getMessage() != null
                && e.getMostSpecificCause().getMessage().contains("uk_application_candidate_job");
        return ResponseEntity.status(409).body(body(duplicate ? "ALREADY_APPLIED" : "CONFLICT",
                duplicate ? "You have already applied to this job" : "Data conflicts with an existing record"));
    }
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<ErrorBody> stale() { return ResponseEntity.status(409).body(body("STALE_VERSION", "Application changed; reload before retrying")); }
    @ExceptionHandler({org.springframework.dao.DataAccessResourceFailureException.class, org.springframework.transaction.CannotCreateTransactionException.class})
    ResponseEntity<ErrorBody> database() { return ResponseEntity.status(503).body(body("DEPENDENCY_UNAVAILABLE", "Database is unavailable")); }
    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<ErrorBody> unexpected(RuntimeException e) {
        if (e instanceof org.springframework.security.access.AccessDeniedException)
            return ResponseEntity.status(403).body(body("FORBIDDEN", "Insufficient permissions"));
        log.error("Unexpected Application Service failure", e);
        return ResponseEntity.internalServerError().body(body("INTERNAL_ERROR", "Unable to process application request"));
    }
}
