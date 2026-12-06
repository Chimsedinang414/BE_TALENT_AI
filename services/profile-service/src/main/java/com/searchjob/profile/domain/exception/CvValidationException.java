package com.searchjob.profile.domain.exception;

import java.util.List;

/**
 * Raised when CV document input or Tiptap content violates structural or schema validation rules.
 */
public class CvValidationException extends ProfileDomainException {

    public static final String ERROR_CODE = "VALIDATION_FAILED";

    private final List<FieldError> fieldErrors;

    public CvValidationException(String message) {
        this(message, List.of());
    }

    public CvValidationException(String message, List<FieldError> fieldErrors) {
        super(ERROR_CODE, message);
        this.fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
    }

    public CvValidationException(String message, String field, String code) {
        this(message, List.of(new FieldError(field, code, message)));
    }

    public List<FieldError> getFieldErrors() {
        return fieldErrors;
    }

    /**
     * Field-level validation error detail.
     */
    public record FieldError(String field, String code, String message) {
    }
}
