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
        if (!mailEnabled) {
            log.info("[Email] Mail sending disabled by config: to={}, subject={}", toEmail, subject);
            return;
        }
        if (toEmail == null || toEmail.isBlank()) {
            log.warn("[Email] Recipient email is blank, skipping: subject={}", subject);
            return;
        }
        if (mailSender == null) {
            log.warn("[Email] JavaMailSender bean not available, skipping email: to={}", toEmail);
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED, StandardCharsets.UTF_8.name());

            helper.setFrom(fromEmail, fromName);
            helper.setTo(toEmail);
            helper.setSubject(subject);
            helper.setText(bodyHtml, true);

            mailSender.send(message);
            log.info("[Email] Email sent successfully: to={}, subject={}", toEmail, subject);
        } catch (Exception ex) {
            log.error("[Email] Failed to send email to {}: {}", toEmail, ex.getMessage(), ex);
        }
    }
}

