package com.searchjob.auth.adapter.out.mail;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

class SmtpEmailNotificationAdapterTest {

    @Test
    @DisplayName("Should format plain text and escaped HTML templates with 6-digit OTP")
    void should_buildPlainTextAndEscapedHtmlTemplates() {
        SmtpEmailNotificationAdapter adapter = new SmtpEmailNotificationAdapter(
                fixedProvider(null), "http://localhost:3000/", "noreply@talentai.vn", "TalentAI <Admin>");

        String plain = adapter.buildPasswordResetPlainText("Alice", "482910");
        assertThat(plain).contains("Alice", "482910", "TalentAI <Admin>", "5 phút");

        String html = adapter.buildPasswordResetHtml("<script>Alice</script>", "482910");
        assertThat(html).contains("&lt;script&gt;Alice&lt;/script&gt;", "482910", "TalentAI &lt;Admin&gt;");
        assertThat(html).doesNotContain("<script>Alice");
    }

    @Test
    @DisplayName("Should dispatch multipart MIME password reset email when JavaMailSender is configured")
    void should_sendMimeMessage_when_mailSenderAvailable() throws Exception {
        RecordingJavaMailSender mailSender = new RecordingJavaMailSender();
        SmtpEmailNotificationAdapter adapter = new SmtpEmailNotificationAdapter(
                fixedProvider(mailSender), "http://localhost:3000", "noreply@talentai.vn", "TalentAI Platform");

        adapter.sendPasswordResetEmail("user@example.com", "Alice", "918273");

        assertThat(mailSender.sentMessages).hasSize(1);
        MimeMessage sent = mailSender.sentMessages.get(0);
        assertThat(sent.getSubject()).isEqualTo("Mã OTP xác nhận đổi mật khẩu - TalentAI Platform");
        assertThat(sent.getAllRecipients()[0].toString()).contains("user@example.com");
    }

    @Test
    @DisplayName("Should skip gracefully when JavaMailSender bean is absent")
    void should_skipGracefully_when_mailSenderMissing() {
        SmtpEmailNotificationAdapter adapter = new SmtpEmailNotificationAdapter(
                fixedProvider(null), "http://localhost:3000", "noreply@talentai.vn", "TalentAI Platform");

        assertThatNoException().isThrownBy(() -> adapter.sendPasswordResetEmail("user@example.com", null, "123456"));
    }

    @Test
    @DisplayName("Should catch SMTP runtime errors without interrupting password reset flow")
    void should_catchMailSendException_when_smtpFails() {
        RecordingJavaMailSender mailSender = new RecordingJavaMailSender();
        mailSender.failOnSend = true;
        SmtpEmailNotificationAdapter adapter = new SmtpEmailNotificationAdapter(
                fixedProvider(mailSender), "http://localhost:3000", "noreply@talentai.vn", "TalentAI Platform");

        assertThatNoException().isThrownBy(() -> adapter.sendPasswordResetEmail("user@example.com", "Alice", "654321"));
    }

    private static ObjectProvider<JavaMailSender> fixedProvider(JavaMailSender instance) {
        return new ObjectProvider<>() {
            @Override
            public JavaMailSender getObject(Object... args) throws BeansException {
                return instance;
            }

            @Override
            public JavaMailSender getIfAvailable() throws BeansException {
                return instance;
            }

            @Override
            public JavaMailSender getIfUnique() throws BeansException {
                return instance;
            }

            @Override
            public JavaMailSender getObject() throws BeansException {
                return instance;
            }

            @Override
            public Iterator<JavaMailSender> iterator() {
                return instance != null ? List.of(instance).iterator() : List.<JavaMailSender>of().iterator();
            }
        };
    }

    private static final class RecordingJavaMailSender implements JavaMailSender {
        private final List<MimeMessage> sentMessages = new ArrayList<>();
        private boolean failOnSend = false;

        @Override
        public MimeMessage createMimeMessage() {
            return new MimeMessage(Session.getInstance(new Properties()));
        }

        @Override
        public MimeMessage createMimeMessage(InputStream contentStream) {
            return createMimeMessage();
        }

        @Override
        public void send(MimeMessage mimeMessage) {
            if (failOnSend) {
                throw new MailSendException("Simulated SMTP outage");
            }
            sentMessages.add(mimeMessage);
        }

        @Override
        public void send(MimeMessage... mimeMessages) {
            for (MimeMessage message : mimeMessages) {
                send(message);
            }
        }

        @Override
        public void send(SimpleMailMessage simpleMessage) {
        }

        @Override
        public void send(SimpleMailMessage... simpleMessages) {
        }
    }
}
