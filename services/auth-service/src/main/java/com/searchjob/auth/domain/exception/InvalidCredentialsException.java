package com.searchjob.auth.domain.exception;

public class InvalidCredentialsException extends AuthException {

    public InvalidCredentialsException(String message) {
        super("INVALID_CREDENTIALS", message, AuthDomainStatus.UNAUTHORIZED);
    }

    public InvalidCredentialsException() {
        this("Invalid email or password");
    }
}
