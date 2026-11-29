package com.searchjob.auth.domain.exception;

/** Base pure-Java domain exception carrying standardized error code, status, and optional details. */
public class AuthException extends RuntimeException {

    private final String errorCode;
    private final AuthDomainStatus status;
    private final Object details;

    public AuthException(String errorCode, String message, AuthDomainStatus status, Object details) {
        super(message);
        this.errorCode = errorCode;
        this.status = status;
        this.details = details;
    }

    public AuthException(String errorCode, String message, AuthDomainStatus status) {
        this(errorCode, message, status, null);
    }

    public String getErrorCode() {
        return errorCode;
    }

    public AuthDomainStatus getStatus() {
        return status;
    }

    public Object getDetails() {
        return details;
    }
}
