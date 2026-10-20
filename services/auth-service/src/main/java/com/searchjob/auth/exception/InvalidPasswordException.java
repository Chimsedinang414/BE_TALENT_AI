package com.searchjob.auth.exception;

import org.springframework.http.HttpStatus;

public class InvalidPasswordException extends AuthException {
    public InvalidPasswordException(String message) {
        super("INVALID_PASSWORD", message, HttpStatus.BAD_REQUEST);
    }
}
