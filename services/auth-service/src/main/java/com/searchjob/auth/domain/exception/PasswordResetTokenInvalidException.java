package com.searchjob.auth.domain.exception;

public class PasswordResetTokenInvalidException extends AuthException {

    public PasswordResetTokenInvalidException(String message) {
        super("PASSWORD_RESET_TOKEN_INVALID", message, AuthDomainStatus.BAD_REQUEST);
    }

    public PasswordResetTokenInvalidException() {
        this("Password reset token is invalid, expired, or already used");
    }
}
