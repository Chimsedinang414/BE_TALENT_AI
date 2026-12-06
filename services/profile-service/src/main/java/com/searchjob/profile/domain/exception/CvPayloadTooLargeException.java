package com.searchjob.profile.domain.exception;

/**
 * Raised when a CV document payload exceeds allowed size limits.
 */
public class CvPayloadTooLargeException extends ProfileDomainException {

    public static final String ERROR_CODE = "PAYLOAD_TOO_LARGE";

    public CvPayloadTooLargeException(String message) {
        super(ERROR_CODE, message);
    }
}
