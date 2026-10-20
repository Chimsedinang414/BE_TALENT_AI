package com.searchjob.auth.exception;

import org.springframework.http.HttpStatus;

public class EmailAlreadyExistsException extends AuthException {
    public EmailAlreadyExistsException(String message) {
        super("EMAIL_ALREADY_EXISTS", message, HttpStatus.CONFLICT);
    }

    public EmailAlreadyExistsException() {
        this("An account with this email already exists");
    }
}
