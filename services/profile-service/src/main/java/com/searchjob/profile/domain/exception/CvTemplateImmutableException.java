package com.searchjob.profile.domain.exception;

/**
 * Raised when an update attempts to change the immutable templateId of an existing CV document.
 */
public class CvTemplateImmutableException extends ProfileDomainException {

    public static final String ERROR_CODE = "CV_TEMPLATE_IMMUTABLE";

    public CvTemplateImmutableException(String message) {
        super(ERROR_CODE, message);
    }
}
