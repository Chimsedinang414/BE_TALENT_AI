package com.searchjob.auth.domain.exception;

public class EmailAlreadyExistsException extends AuthException {

    public EmailAlreadyExistsException(String message) {
        super("EMAIL_ALREADY_EXISTS", message, AuthDomainStatus.CONFLICT);
    }

    public EmailAlreadyExistsException() {
        this("An account with this email already exists");
    }
}
