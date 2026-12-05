package com.searchjob.auth.application.port.in;

/** Input command for email/password authentication with optional client IP context. */
public record LoginCommand(
        String email,
        String password,
        String clientIp
) {
    public LoginCommand(String email, String password) {
        this(email, password, null);
    }
}
