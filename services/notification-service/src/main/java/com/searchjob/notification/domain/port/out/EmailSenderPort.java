package com.searchjob.notification.domain.port.out;

/**
 * Outbound port: SMTP / external email provider transmission.
 */
public interface EmailSenderPort {

    void sendEmail(String toEmail, String subject, String bodyHtml);

    boolean sendEmailSync(String toEmail, String subject, String bodyHtml);
}
