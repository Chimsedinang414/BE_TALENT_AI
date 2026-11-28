package com.searchjob.profile.domain.exception;

/**
 * Base domain exception carrying a standardized error code independent of transport mechanisms.
 */
public abstract class ProfileDomainException extends RuntimeException {

    private final String errorCode;

    protected ProfileDomainException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    protected ProfileDomainException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
