package com.searchjob.auth.service.mail;

import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

public class RealEmailOtpSendTest {

    private static final Logger log = LoggerFactory.getLogger(RealEmailOtpSendTest.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    record TestRecipient(String email, String fullName) {}

    @Test
    void testSendRealOtpEmails() throws Exception {
        Properties envProps = new Properties();
        File envFile = new File("../../.env");
        if (!envFile.exists()) {
            envFile = new File(".env");
        }
        if (envFile.exists()) {
            try (FileInputStream fis = new FileInputStream(envFile)) {
                envProps.load(fis);
            }
        }

        String host = getProp("MAIL_HOST", envProps, "smtp.gmail.com");
        int port = Integer.parseInt(getProp("MAIL_PORT", envProps, "587"));
        String username = getProp("MAIL_USERNAME", envProps, getProp("SMTP_USER", envProps, ""));
        String password = getProp("MAIL_PASSWORD", envProps, getProp("SMTP_PASSWORD", envProps, ""));
        String fromEmail = getProp("MAIL_FROM", envProps, username);
        String fromName = getProp("MAIL_FROM_NAME", envProps, "TalentAI Platform");

        log.info("[RealEmailOtpTest] Connecting to SMTP host={}:{}, fromEmail={}, fromName={}",
                host, port, fromEmail, fromName);

        org.junit.jupiter.api.Assumptions.assumeTrue(
                username != null && !username.isBlank() && password != null && !password.isBlank(),
                "Skipping real email OTP test because MAIL_USERNAME or MAIL_PASSWORD is not configured"
        );

        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost(host);
        mailSender.setPort(port);
        mailSender.setUsername(username);
        mailSender.setPassword(password);

        Properties props = mailSender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.starttls.required", "true");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");

        EmailServiceImpl emailService = new EmailServiceImpl(
                new StaticObjectProvider<>(mailSender),
                "http://localhost:3000",
                fromEmail,
                fromName
        );

        List<TestRecipient> recipients = List.of(
                new TestRecipient("dinhluu1259@gmail.com", "Lưu Đình"),
                new TestRecipient("nguyenthinguyet15082004@gmail.com", "Nguyễn Thị Nguyệt"),
                new TestRecipient("thuanbuivan2004@gmail.com", "Bùi Văn Thuận"),
                new TestRecipient("leducman6b@gmail.com", "Lê Đức Mẫn"),
                new TestRecipient("204anhquan@gmail.com", "Anh Quân")
        );

        Map<String, String> results = new LinkedHashMap<>();

        for (TestRecipient recipient : recipients) {
            int otpNumber = 100000 + SECURE_RANDOM.nextInt(900000);
            String otpCode = String.valueOf(otpNumber);

            log.info("[RealEmailOtpTest] Preparing email for: {} ({}) with OTP: {}",
                    recipient.email(), recipient.fullName(), otpCode);

            try {
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(
                        message,
                        MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                        StandardCharsets.UTF_8.name()
                );

                helper.setFrom(fromEmail, fromName);
                helper.setTo(recipient.email());
                helper.setSubject("Mã OTP xác nhận đổi mật khẩu - " + fromName);

                String htmlBody = emailService.buildPasswordResetHtml(recipient.fullName(), otpCode);
                String plainText = emailService.buildPasswordResetPlainText(recipient.fullName(), otpCode);
                helper.setText(plainText, htmlBody);

                mailSender.send(message);
                log.info("[RealEmailOtpTest] SUCCESS! Sent OTP email to {}", recipient.email());
                results.put(recipient.email(), "SUCCESS (OTP: " + otpCode + ")");
            } catch (Exception ex) {
                log.error("[RealEmailOtpTest] FAILED to send email to {}: {}", recipient.email(), ex.getMessage(), ex);
                results.put(recipient.email(), "FAILED: " + ex.getMessage());
            }
        }

        log.info("[RealEmailOtpTest] ===== TEST RESULTS SUMMARY =====");
        results.forEach((email, status) -> log.info("  * {} -> {}", email, status));

        boolean anySuccess = results.values().stream().anyMatch(s -> s.startsWith("SUCCESS"));
        assertThat(anySuccess)
                .as("At least one email should be successfully sent via SMTP")
                .isTrue();
    }

    private String getProp(String key, Properties props, String defaultValue) {
        String envVal = System.getenv(key);
        if (envVal != null && !envVal.isBlank()) {
            return envVal;
        }
        String fileVal = props.getProperty(key);
        if (fileVal != null && !fileVal.isBlank()) {
            return fileVal;
        }
        return defaultValue;
    }

    private static class StaticObjectProvider<T> implements org.springframework.beans.factory.ObjectProvider<T> {
        private final T object;

        public StaticObjectProvider(T object) {
            this.object = object;
        }

        @Override
        public T getObject(Object... args) {
            return object;
        }

        @Override
        public T getIfAvailable() {
            return object;
        }

        @Override
        public T getIfUnique() {
            return object;
        }

        @Override
        public T getObject() {
            return object;
        }
    }
}
