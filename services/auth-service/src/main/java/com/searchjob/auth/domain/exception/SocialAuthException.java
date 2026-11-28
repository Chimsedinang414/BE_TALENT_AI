package com.searchjob.auth.domain.exception;

public class SocialAuthException extends AuthException {

    public SocialAuthException(String message) {
        super("SOCIAL_AUTH_FAILED", message, AuthDomainStatus.UNAUTHORIZED);
    }

    public SocialAuthException(String message, AuthDomainStatus status) {
        super("SOCIAL_AUTH_FAILED", message, status);
    }
}
