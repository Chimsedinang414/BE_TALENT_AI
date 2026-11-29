package com.searchjob.auth.application.port.in;

import java.util.UUID;

/** Inbound port for password change, OTP verification, and reset workflows. */
public interface PasswordUseCases {

    void changePassword(UUID userId, ChangePasswordCommand command);

    void requestPasswordReset(String email);

    void verifyOtp(String token);

    void resetPassword(ResetPasswordCommand command);
}
