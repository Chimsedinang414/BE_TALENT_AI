package com.searchjob.auth.application.port.out;

/** Outbound port for dispatching transactional authentication emails (password reset OTPs). */
public interface EmailNotificationPort {

    void sendPasswordResetEmail(String recipientEmail, String recipientName, String resetToken);
}
