package com.searchjob.auth.exception;

import org.springframework.http.HttpStatus;

public class PasswordResetTokenInvalidException extends AuthException {
    public PasswordResetTokenInvalidException(String message) {
        super("PASSWORD_RESET_TOKEN_INVALID", message, HttpStatus.BAD_REQUEST);
    }

    public PasswordResetTokenInvalidException() {
        this("Password reset token is invalid, expired, or already used");
    }
}
