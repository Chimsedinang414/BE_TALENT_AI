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
        mailSender.setUsername("204anhquan@gmail.com");
        mailSender.setPassword("ijphwqxlplovsmgd");

        Properties props = mailSender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom("204anhquan@gmail.com", "TalentAI System Test");
        helper.setTo("204anhquan@gmail.com");
        helper.setSubject("[TalentAI] Test gửi mail từ Notification Service");
        helper.setText("<h3>Xin chào!</h3><p>Đây là email kiểm tra kết nối thực tế từ Notification Service của hệ thống TalentAI.</p>", true);

        System.out.println("Connecting to smtp.gmail.com and sending test email...");
        mailSender.send(message);
        System.out.println("SUCCESS! Real email sent successfully to 204anhquan@gmail.com");
    }
}
