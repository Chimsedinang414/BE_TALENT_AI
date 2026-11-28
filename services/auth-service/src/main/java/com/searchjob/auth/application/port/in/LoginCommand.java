package com.searchjob.auth.application.port.in;

/** Input command for email/password authentication. */
public record LoginCommand(
        String email,
        String password
) {}
