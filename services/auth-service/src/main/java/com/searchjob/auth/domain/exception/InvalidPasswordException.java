package com.searchjob.auth.domain.exception;

public class InvalidPasswordException extends AuthException {

    public InvalidPasswordException(String message) {
        super("INVALID_PASSWORD", message, AuthDomainStatus.BAD_REQUEST);
    }
}
