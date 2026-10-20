package com.searchjob.auth.exception;

import org.springframework.http.HttpStatus;

public class TokenExpiredException extends AuthException {
    public TokenExpiredException(String message) {
        super("TOKEN_EXPIRED", message, HttpStatus.UNAUTHORIZED);
    }

    public TokenExpiredException() {
        this("Access token has expired");
    }
}
