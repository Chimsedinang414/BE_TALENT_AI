package com.searchjob.auth.domain.exception;

/** Raised when authentication cannot safely read or update shared security state. */
public class AuthSecurityStateUnavailableException extends AuthException {

    public AuthSecurityStateUnavailableException(String operation, Throwable cause) {
        super(
                "AUTH_SECURITY_STATE_UNAVAILABLE",
                "Authentication security state is temporarily unavailable while attempting to " + operation,
                AuthDomainStatus.SERVICE_UNAVAILABLE
        );
        initCause(cause);
    }

    public AuthSecurityStateUnavailableException(String operation) {
        this(operation, null);
    }
}
