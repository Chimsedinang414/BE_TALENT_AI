package com.searchjob.application.interfaceadapter.controller.rest;

import com.searchjob.application.domain.ApplicationException;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** The interview web contract uses 422. Existing application endpoints retain their 400 behavior. */
@Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes={RecruiterInterviewController.class, CandidateInterviewController.class})
public class InterviewApiErrors {
    @ExceptionHandler(ApplicationException.class)
    ResponseEntity<ApiErrors.ErrorBody> business(ApplicationException e) {
        int status = e.kind() == ApplicationException.Kind.INVALID_INPUT ? 422 : com.searchjob.application.interfaceadapter.presenter.rest.FailurePresenter.status(e);
        return ResponseEntity.status(status).body(ApiErrors.body(e.code(), e.getMessage()));
    }
    @ExceptionHandler({org.springframework.web.bind.MethodArgumentNotValidException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.method.annotation.HandlerMethodValidationException.class,
            jakarta.validation.ConstraintViolationException.class})
    ResponseEntity<ApiErrors.ErrorBody> invalid() { return ResponseEntity.unprocessableContent().body(ApiErrors.body("VALIDATION_FAILED", "Invalid interview body or query parameter")); }
}
