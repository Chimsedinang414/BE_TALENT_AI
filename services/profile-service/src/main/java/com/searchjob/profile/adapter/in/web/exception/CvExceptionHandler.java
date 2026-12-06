package com.searchjob.profile.adapter.in.web.exception;

import com.searchjob.profile.adapter.in.web.CvDocumentController;
import com.searchjob.profile.adapter.in.web.CvTemplateController;
import com.searchjob.profile.adapter.in.web.dto.response.CvErrorResponse;
import com.searchjob.profile.domain.exception.CvAssetInvalidException;
import com.searchjob.profile.domain.exception.CvDocumentNotFoundException;
import com.searchjob.profile.domain.exception.CvPayloadTooLargeException;
import com.searchjob.profile.domain.exception.CvRequestKeyReusedException;
import com.searchjob.profile.domain.exception.CvServiceUnavailableException;
import com.searchjob.profile.domain.exception.CvTemplateImmutableException;
import com.searchjob.profile.domain.exception.CvValidationException;
import com.searchjob.profile.domain.exception.CvVersionConflictException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Web exception adapter for CV Editor controllers translating CV domain and binding failures
 * into un-enveloped {@link CvErrorResponse} payloads.
 */
@RestControllerAdvice(assignableTypes = {CvTemplateController.class, CvDocumentController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CvExceptionHandler {

    @ExceptionHandler(CvDocumentNotFoundException.class)
    public ResponseEntity<CvErrorResponse> notFound(CvDocumentNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(CvErrorResponse.of(ex.getErrorCode(), ex.getMessage(), null, null));
    }

    @ExceptionHandler(CvVersionConflictException.class)
    public ResponseEntity<CvErrorResponse> versionConflict(CvVersionConflictException ex) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("documentId", ex.getDocumentId());
        details.put("expectedVersion", ex.getExpectedVersion());
        details.put("currentVersion", ex.getCurrentVersion());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(CvErrorResponse.of(ex.getErrorCode(), ex.getMessage(), details, null));
    }

    @ExceptionHandler(CvRequestKeyReusedException.class)
    public ResponseEntity<CvErrorResponse> requestKeyReused(CvRequestKeyReusedException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(CvErrorResponse.of(ex.getErrorCode(), ex.getMessage(), null, null));
    }

    @ExceptionHandler(CvPayloadTooLargeException.class)
    public ResponseEntity<CvErrorResponse> payloadTooLarge(CvPayloadTooLargeException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(CvErrorResponse.of(ex.getErrorCode(), ex.getMessage(), null, null));
    }

    @ExceptionHandler(CvTemplateImmutableException.class)
    public ResponseEntity<CvErrorResponse> templateImmutable(CvTemplateImmutableException ex) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(CvErrorResponse.of(ex.getErrorCode(), ex.getMessage(), null, null));
    }

    @ExceptionHandler({CvAssetInvalidException.class, MaxUploadSizeExceededException.class})
    public ResponseEntity<CvErrorResponse> assetInvalid(Exception ex) {
        String message = ex instanceof MaxUploadSizeExceededException
                ? "Avatar image must not exceed 2 MiB"
                : ex.getMessage();
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(CvErrorResponse.of(CvAssetInvalidException.ERROR_CODE, message, null, null));
    }

    @ExceptionHandler(CvValidationException.class)
    public ResponseEntity<CvErrorResponse> validation(CvValidationException ex) {
        List<CvErrorResponse.FieldError> fieldErrors = ex.getFieldErrors().stream()
                .map(fe -> new CvErrorResponse.FieldError(fe.field(), fe.code(), fe.message()))
                .toList();
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(CvErrorResponse.of(ex.getErrorCode(), ex.getMessage(), null, fieldErrors));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<CvErrorResponse> methodArgumentNotValid(MethodArgumentNotValidException ex) {
        List<CvErrorResponse.FieldError> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new CvErrorResponse.FieldError(fe.getField(), "VALIDATION_FAILED", fe.getDefaultMessage()))
                .toList();
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(CvErrorResponse.of("VALIDATION_FAILED", "Request validation failed", null, fieldErrors));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<CvErrorResponse> unreadableBody(HttpMessageNotReadableException ex) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(CvErrorResponse.of("VALIDATION_FAILED", "Malformed or missing JSON request body", null, null));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<CvErrorResponse> missingParam(MissingServletRequestParameterException ex) {
        List<CvErrorResponse.FieldError> fieldErrors = List.of(
                new CvErrorResponse.FieldError(ex.getParameterName(), "VALIDATION_FAILED",
                        "Required query parameter '" + ex.getParameterName() + "' is missing"));
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(CvErrorResponse.of("VALIDATION_FAILED",
                        "Required query parameter '" + ex.getParameterName() + "' is missing", null, fieldErrors));
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<CvErrorResponse> missingPart(MissingServletRequestPartException ex) {
        List<CvErrorResponse.FieldError> fieldErrors = List.of(
                new CvErrorResponse.FieldError(ex.getRequestPartName(), "VALIDATION_FAILED",
                        "Required multipart part '" + ex.getRequestPartName() + "' is missing"));
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(CvErrorResponse.of("VALIDATION_FAILED",
                        "Required multipart field '" + ex.getRequestPartName() + "' is missing", null, fieldErrors));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<CvErrorResponse> typeMismatch(MethodArgumentTypeMismatchException ex) {
        String field = ex.getName();
        List<CvErrorResponse.FieldError> fieldErrors = List.of(
                new CvErrorResponse.FieldError(field, "VALIDATION_FAILED",
                        "Invalid value for parameter '" + field + "'"));
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(CvErrorResponse.of("VALIDATION_FAILED",
                        "Invalid value for parameter '" + field + "'", null, fieldErrors));
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<CvErrorResponse> invalidMultipart(MultipartException ex) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(CvErrorResponse.of("VALIDATION_FAILED", "Invalid multipart upload request", null, null));
    }

    @ExceptionHandler(CvServiceUnavailableException.class)
    public ResponseEntity<CvErrorResponse> serviceUnavailable(CvServiceUnavailableException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(CvErrorResponse.of(ex.getErrorCode(), ex.getMessage(), null, null));
    }
}
