package com.searchjob.notification.adapter.out.email;

import com.searchjob.notification.domain.port.out.EmailSenderPort;
import com.searchjob.notification.service.EmailService;

/**
 * Outbound adapter: wraps existing EmailService to implement pure EmailSenderPort.
 */
public class SmtpEmailAdapter implements EmailSenderPort {

    private final EmailService emailService;

    public SmtpEmailAdapter(EmailService emailService) {
        this.emailService = emailService;
    }

    @Override
    public void sendEmail(String toEmail, String subject, String bodyHtml) {
        emailService.sendEmail(toEmail, subject, bodyHtml);
    }

    @Override
    public boolean sendEmailSync(String toEmail, String subject, String bodyHtml) {
        return emailService.sendEmailSync(toEmail, subject, bodyHtml);
    }
}
