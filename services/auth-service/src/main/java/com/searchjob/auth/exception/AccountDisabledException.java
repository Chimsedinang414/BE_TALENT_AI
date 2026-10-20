package com.searchjob.auth.exception;

import org.springframework.http.HttpStatus;

public class AccountDisabledException extends AuthException {
    public AccountDisabledException(String message) {
        super("ACCOUNT_DISABLED", message, HttpStatus.FORBIDDEN);
    }

    public AccountDisabledException() {
        this("Account has been disabled");
    }
}
