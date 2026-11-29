package com.searchjob.auth.domain.exception;

public class TokenExpiredException extends AuthException {

    public TokenExpiredException(String message) {
        super("TOKEN_EXPIRED", message, AuthDomainStatus.UNAUTHORIZED);
    }

    public TokenExpiredException() {
        this("Access token has expired");
    }
}
