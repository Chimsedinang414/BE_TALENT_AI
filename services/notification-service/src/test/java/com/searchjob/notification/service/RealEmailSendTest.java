package com.searchjob.notification.service;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import jakarta.mail.internet.MimeMessage;

import java.util.Properties;

public class RealEmailSendTest {

    @Test
    @Disabled("Chỉ bật khi muốn kiểm tra kết nối gửi email thật ra ngoài internet qua Google SMTP")
    void testSendRealEmail() throws Exception {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost("smtp.gmail.com");
        mailSender.setPort(587);
        String testUser = System.getenv().getOrDefault("TEST_GMAIL_USER", "test@talentai.vn");
        String testPassword = System.getenv().getOrDefault("TEST_GMAIL_APP_PASSWORD", "");
        mailSender.setUsername(testUser);
        mailSender.setPassword(testPassword);

        Properties props = mailSender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(testUser, "TalentAI System Test");
        helper.setTo(testUser);
        helper.setSubject("[TalentAI] Test gửi mail từ Notification Service");
        helper.setText("<h3>Xin chào!</h3><p>Đây là email kiểm tra kết nối thực tế từ Notification Service của hệ thống TalentAI.</p>", true);

        System.out.println("Connecting to smtp.gmail.com and sending test email...");
        if (!testPassword.isBlank()) {
            mailSender.send(message);
            System.out.println("SUCCESS! Real email sent successfully to " + testUser);
        } else {
            System.out.println("SKIPPED: TEST_GMAIL_APP_PASSWORD env var is not set.");
        }
    }
}
