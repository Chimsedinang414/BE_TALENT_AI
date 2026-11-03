package com.searchjob.auth.service.mail;

/**
 * Service interface for dispatching transactional emails (password reset, account notifications).
 */
public interface EmailService {

    /**
     * Send password reset instructions containing a secure redirect link to the user's email.
     *
     * @param recipientEmail the recipient's email address
     * @param recipientName  display name of the user (or email if display name is null/empty)
     * @param resetToken     the raw 64-character hex password reset token
     */
    void sendPasswordResetEmail(String recipientEmail, String recipientName, String resetToken);
}

