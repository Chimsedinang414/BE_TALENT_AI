package com.searchjob.auth.service.mail;

import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.lang.reflect.Proxy;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class EmailServiceTest {

    private final Session session = Session.getInstance(new Properties());

    @Test
    @DisplayName("should build HTML and plain text template containing recipient name, OTP code, security warning and 5 min expiry")
    void should_build_html_template_with_required_elements() {
        EmailServiceImpl emailService = new EmailServiceImpl(
                new StaticObjectProvider<>(null),
                "http://localhost:3000",
                "noreply@talentai.vn",
                "TalentAI Platform"
        );

        String otpCode = "582914";
        String html = emailService.buildPasswordResetHtml("Nguyễn Văn A", otpCode);
        String plainText = emailService.buildPasswordResetPlainText("Nguyễn Văn A", otpCode);

        assertThat(html)
                .contains("TalentAI Platform")
                .contains("Xin chào <strong>Nguyễn Văn A</strong>")
                .contains("Mã OTP xác nhận của bạn là:")
                .contains(otpCode)
                .contains("5 phút")
                .contains("Vui lòng không chia sẻ mã OTP này");

        assertThat(plainText)
                .contains("Xin chào Nguyễn Văn A")
                .contains("**" + otpCode + "**")
                .contains("5 phút")
                .contains("Đội ngũ hỗ trợ TalentAI Platform");
    }

    @Test
    @DisplayName("should send email successfully when JavaMailSender is available")
    void should_send_email_successfully_when_sender_available() throws Exception {
        AtomicBoolean sendCalled = new AtomicBoolean(false);
        AtomicReference<MimeMessage> sentMessage = new AtomicReference<>();

        JavaMailSender mailSender = (JavaMailSender) Proxy.newProxyInstance(
                JavaMailSender.class.getClassLoader(),
                new Class<?>[]{JavaMailSender.class},
                (proxy, method, args) -> {
                    if ("createMimeMessage".equals(method.getName())) {
                        return new MimeMessage(session);
                    }
                    if ("send".equals(method.getName()) && args != null && args.length == 1) {
                        sendCalled.set(true);
                        if (args[0] instanceof MimeMessage) {
                            sentMessage.set((MimeMessage) args[0]);
                        }
                        return null;
                    }
                    return null;
                }
        );

        EmailServiceImpl emailService = new EmailServiceImpl(
                new StaticObjectProvider<>(mailSender),
                "https://talentai.vn",
                "noreply@talentai.vn",
                "TalentAI"
        );

        emailService.sendPasswordResetEmail("candidate@talentai.vn", "Nguyễn Candidate", "sample-token-123");

        assertThat(sendCalled.get()).isTrue();
        MimeMessage message = sentMessage.get();
        assertThat(message).isNotNull();
        assertThat(message.getSubject()).contains("Mã OTP xác nhận đổi mật khẩu");

        Address[] recipients = message.getRecipients(Message.RecipientType.TO);
        assertThat(recipients).isNotNull().hasSize(1);
        assertThat(recipients[0].toString()).isEqualTo("candidate@talentai.vn");
    }

    @Test
    @DisplayName("should fallback gracefully without throwing exception when JavaMailSender is null")
    void should_fallback_gracefully_when_mail_sender_is_null() {
        EmailServiceImpl emailService = new EmailServiceImpl(
                new StaticObjectProvider<>(null),
                "http://localhost:3000",
                "noreply@talentai.vn",
                "TalentAI Platform"
        );

        assertThatCode(() -> emailService.sendPasswordResetEmail("user@example.com", "User", "token-xyz"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should catch and log error gracefully when mail server fails to send")
    void should_catch_error_gracefully_when_send_fails() {
        JavaMailSender failingSender = (JavaMailSender) Proxy.newProxyInstance(
                JavaMailSender.class.getClassLoader(),
                new Class<?>[]{JavaMailSender.class},
                (proxy, method, args) -> {
                    if ("createMimeMessage".equals(method.getName())) {
                        return new MimeMessage(session);
                    }
                    if ("send".equals(method.getName())) {
                        throw new MailSendException("SMTP connection timed out");
                    }
                    return null;
                }
        );

        EmailServiceImpl emailService = new EmailServiceImpl(
                new StaticObjectProvider<>(failingSender),
                "http://localhost:3000",
                "noreply@talentai.vn",
                "TalentAI Platform"
        );

        assertThatCode(() -> emailService.sendPasswordResetEmail("user@example.com", "User", "token-xyz"))
                .doesNotThrowAnyException();
    }

    /**
     * Simple static provider implementing Spring's ObjectProvider for unit testing.
     */
    private static class StaticObjectProvider<T> implements ObjectProvider<T> {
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

