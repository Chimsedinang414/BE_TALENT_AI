package com.searchjob.profile.domain.exception;

/**
 * Raised when a requested CV document or private CV asset does not exist or is soft-deleted.
 */
public class CvDocumentNotFoundException extends ProfileDomainException {

    public static final String ERROR_CODE = "CV_DOCUMENT_NOT_FOUND";

    public CvDocumentNotFoundException(String message) {
        super(ERROR_CODE, message);
    }

    public CvDocumentNotFoundException(String message, Throwable cause) {
        super(ERROR_CODE, message, cause);
    }
}
