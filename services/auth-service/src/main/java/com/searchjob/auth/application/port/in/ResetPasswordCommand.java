package com.searchjob.auth.application.port.in;

/** Input command for completing password reset using an email OTP token. */
public record ResetPasswordCommand(
        String token,
        String newPassword,
        String confirmPassword
) {}
