package com.searchjob.auth.exception;

import org.springframework.http.HttpStatus;

public class RefreshTokenInvalidException extends AuthException {
    public RefreshTokenInvalidException(String message) {
        super("REFRESH_TOKEN_INVALID", message, HttpStatus.UNAUTHORIZED);
    }

    public RefreshTokenInvalidException() {
        this("Refresh token is invalid or expired");
    }
}
