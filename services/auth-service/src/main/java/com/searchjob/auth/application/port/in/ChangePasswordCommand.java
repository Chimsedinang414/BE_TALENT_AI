package com.searchjob.auth.application.port.in;

/** Input command for changing password while authenticated. */
public record ChangePasswordCommand(
        String currentPassword,
        String newPassword,
        String confirmPassword
) {}
