package com.searchjob.auth.domain.exception;

public class AccountDisabledException extends AuthException {

    public AccountDisabledException(String message) {
        super("ACCOUNT_DISABLED", message, AuthDomainStatus.FORBIDDEN);
    }

    public AccountDisabledException() {
        this("Account has been disabled");
    }
}
