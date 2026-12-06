package com.searchjob.profile.domain.exception;

/**
 * Raised when a clientRequestId idempotency key is reused with a different request payload.
 */
public class CvRequestKeyReusedException extends ProfileDomainException {

    public static final String ERROR_CODE = "CV_REQUEST_KEY_REUSED";

    public CvRequestKeyReusedException(String message) {
        super(ERROR_CODE, message);
    }
}
