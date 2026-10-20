package com.searchjob.auth.exception;

import org.springframework.http.HttpStatus;

public class SocialAuthException extends AuthException {
    public SocialAuthException(String message) {
        super("SOCIAL_AUTH_FAILED", message, HttpStatus.UNAUTHORIZED);
    }

    public SocialAuthException(String message, HttpStatus status) {
        super("SOCIAL_AUTH_FAILED", message, status);
    }
}
