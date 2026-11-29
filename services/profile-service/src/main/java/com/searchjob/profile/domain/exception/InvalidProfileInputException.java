package com.searchjob.profile.domain.exception;

/**
 * Raised when candidate profile data or uploaded file content violates domain validation rules.
 */
public class InvalidProfileInputException extends ProfileDomainException {

    public InvalidProfileInputException(String message) {
        super("VALIDATION_FAILED", message);
    }

    public InvalidProfileInputException(String message, Throwable cause) {
        super("VALIDATION_FAILED", message, cause);
    }
}
