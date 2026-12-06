package com.searchjob.profile.domain.exception;

/**
 * Raised when a downstream dependency required for CV operations (such as media storage) is unavailable.
 */
public class CvServiceUnavailableException extends ProfileDomainException {

    public static final String ERROR_CODE = "SERVICE_UNAVAILABLE";

    public CvServiceUnavailableException(String message) {
        super(ERROR_CODE, message);
    }

    public CvServiceUnavailableException(String message, Throwable cause) {
        super(ERROR_CODE, message, cause);
    }
}
