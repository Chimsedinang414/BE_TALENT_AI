package com.searchjob.notification.service;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final JavaMailSender mailSender;

    @Value("${mail.from:no-reply@talentai.vn}")
    private String fromEmail;

    @Value("${mail.from-name:TalentAI Notification}")
    private String fromName;

    @Value("${mail.enabled:true}")
    private boolean mailEnabled;

    @Autowired(required = false)
    public EmailService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    @Async
    public void sendEmail(String toEmail, String subject, String bodyHtml) {
        try {
            sendEmailSync(toEmail, subject, bodyHtml);
        } catch (Exception ex) {
            log.error("[Email] Failed to send email to {}: {}", toEmail, ex.getMessage(), ex);
        }
    }

    /**
     * Sends an email synchronously and propagates SMTP/transport exceptions so callers
     * (such as the retry worker) can track delivery failures and schedule retries.
     *
     * @return {@code true} if the message was actually handed to {@link JavaMailSender},
     *         {@code false} if sending was skipped due to configuration or blank address.
     */
    public boolean sendEmailSync(String toEmail, String subject, String bodyHtml) {
        if (!mailEnabled) {
            log.info("[Email] Mail sending disabled by config: to={}, subject={}", toEmail, subject);
            return false;
        }
        if (toEmail == null || toEmail.isBlank()) {
            log.warn("[Email] Recipient email is blank, skipping: subject={}", subject);
            return false;
        }
        if (mailSender == null) {
            log.warn("[Email] JavaMailSender bean not available, skipping email: to={}", toEmail);
            return false;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                    message, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED, StandardCharsets.UTF_8.name());

            helper.setFrom(fromEmail, fromName);
            helper.setTo(toEmail);
            helper.setSubject(subject);
            helper.setText(bodyHtml, true);

            mailSender.send(message);
            log.info("[Email] Email sent successfully: to={}, subject={}", toEmail, subject);
            return true;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to send email to " + toEmail + ": " + ex.getMessage(), ex);
        }
    }
}
