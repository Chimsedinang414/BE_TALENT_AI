package com.searchjob.auth.domain.exception;

public class RefreshTokenInvalidException extends AuthException {

    public RefreshTokenInvalidException(String message) {
        super("REFRESH_TOKEN_INVALID", message, AuthDomainStatus.UNAUTHORIZED);
    }

    public RefreshTokenInvalidException() {
        this("Refresh token is invalid or expired");
    }
}
