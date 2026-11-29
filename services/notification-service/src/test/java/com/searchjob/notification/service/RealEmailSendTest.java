package com.searchjob.notification.service;

import org.junit.jupiter.api.Disabled;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import jakarta.mail.internet.MimeMessage;

import java.util.Properties;

public class RealEmailSendTest {

    @Test
    @Disabled("Chỉ bật khi muốn kiểm tra kết nối gửi email thật ra ngoài internet qua Google SMTP")
    void testSendRealEmail() throws Exception {
        String username = System.getenv("SMTP_TEST_USERNAME");
        String password = System.getenv("SMTP_TEST_PASSWORD");
        String recipient = System.getenv("SMTP_TEST_RECIPIENT");
        assumeTrue(username != null && !username.isBlank()
                && password != null && !password.isBlank()
                && recipient != null && !recipient.isBlank(),
                "Set private SMTP_TEST_USERNAME/PASSWORD/RECIPIENT to run this manual test");
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost("smtp.gmail.com");
        mailSender.setPort(587);
        mailSender.setUsername(username);
        mailSender.setPassword(password);

        Properties props = mailSender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(username, "TalentAI System Test");
        helper.setTo(recipient);
        helper.setSubject("[TalentAI] Test gửi mail từ Notification Service");
        helper.setText("<h3>Xin chào!</h3><p>Đây là email kiểm tra kết nối thực tế từ Notification Service của hệ thống TalentAI.</p>", true);

        System.out.println("Connecting to smtp.gmail.com and sending test email...");
        mailSender.send(message);
        System.out.println("SUCCESS! Manual test email sent.");
    }
}
