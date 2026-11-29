package com.searchjob.auth.adapter.out.mail;

import com.searchjob.auth.application.port.out.EmailNotificationPort;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

/** Outbound SMTP mail adapter implementing {@link EmailNotificationPort}. */
@Component
public class SmtpEmailNotificationAdapter implements EmailNotificationPort {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailNotificationAdapter.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String frontendUrl;
    private final String fromEmail;
    private final String fromName;

    public SmtpEmailNotificationAdapter(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${app.frontend-url:http://localhost:3000}") String frontendUrl,
            @Value("${app.mail.from:noreply@talentai.vn}") String fromEmail,
            @Value("${app.mail.from-name:TalentAI Platform}") String fromName) {
        this.mailSenderProvider = mailSenderProvider;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
        this.fromEmail = fromEmail;
        this.fromName = fromName;
    }

    @Override
    public void sendPasswordResetEmail(String recipientEmail, String recipientName, String resetToken) {
        String safeName = (recipientName != null && !recipientName.isBlank()) ? recipientName.trim() : "Quý khách";

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.error("[EmailService] JavaMailSender is not configured; password reset email was not sent");
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                    message, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED, StandardCharsets.UTF_8.name());

            try {
                helper.setFrom(fromEmail, fromName);
            } catch (UnsupportedEncodingException e) {
                helper.setFrom(fromEmail);
            }

            helper.setTo(recipientEmail);
            helper.setSubject("Mã OTP xác nhận đổi mật khẩu - " + fromName);

            String htmlBody = buildPasswordResetHtml(safeName, resetToken);
            String plainText = buildPasswordResetPlainText(safeName, resetToken);
            helper.setText(plainText, htmlBody);

            mailSender.send(message);
            log.info("[EmailService] Password reset OTP email successfully dispatched to {}", recipientEmail);
        } catch (MessagingException | RuntimeException ex) {
            log.error("[EmailService] Failed to send password reset email: {}", ex.getMessage());
        }
    }

    public String buildPasswordResetPlainText(String recipientName, String otpCode) {
        return "Xin chào " + recipientName + ",\n\n"
                + "Chúng tôi nhận được yêu cầu đổi mật khẩu cho tài khoản của bạn.\n\n"
                + "Mã OTP xác nhận của bạn là:\n\n"
                + "**" + otpCode + "**\n\n"
                + "Mã OTP có hiệu lực trong 5 phút và chỉ được sử dụng một lần.\n\n"
                + "Vui lòng không chia sẻ mã OTP này với bất kỳ ai để đảm bảo an toàn cho tài khoản.\n\n"
                + "Nếu bạn không thực hiện yêu cầu này, vui lòng bỏ qua email.\n\n"
                + "Trân trọng,\n"
                + "Đội ngũ hỗ trợ " + fromName;
    }

    public String buildPasswordResetHtml(String recipientName, String otpCode) {
        return "<!DOCTYPE html>"
                + "<html lang=\"vi\">"
                + "<head>"
                + "  <meta charset=\"UTF-8\">"
                + "  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">"
                + "  <title>Mã OTP đổi mật khẩu</title>"
                + "  <style>"
                + "    body { margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif; background-color: #f4f6f9; color: #1e293b; }"
                + "    .container { max-width: 600px; margin: 30px auto; background-color: #ffffff; border-radius: 12px; overflow: hidden; box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.05), 0 2px 4px -1px rgba(0, 0, 0, 0.03); border: 1px solid #e2e8f0; }"
                + "    .header { background: linear-gradient(135deg, #9261dfff, #1d4ed8); padding: 28px 24px; text-align: center; color: #ffffff; }"
                + "    .brand-title { margin: 0; font-size: 24px; font-weight: 700; letter-spacing: -0.5px; }"
                + "    .content { padding: 32px 28px; line-height: 1.6; font-size: 15px; }"
                + "    .greeting { font-size: 16px; margin-bottom: 16px; color: #0f172a; }"
                + "    .otp-container { text-align: center; margin: 28px 0; }"
                + "    .otp-code { display: inline-block; font-size: 32px; font-weight: 700; letter-spacing: 8px; color: #2563eb; background-color: #eff6ff; border: 2px dashed #3b82f6; border-radius: 8px; padding: 14px 28px; }"
                + "    .notice { margin: 20px 0 12px 0; color: #334155; }"
                + "    .warning { color: #dc2626; font-weight: 500; margin-bottom: 16px; }"
                + "    .footer { background-color: #f8fafc; padding: 20px 24px; font-size: 14px; color: #334155; border-top: 1px solid #e2e8f0; }"
                + "  </style>"
                + "</head>"
                + "<body>"
                + "  <div class=\"container\">"
                + "    <div class=\"header\">"
                + "      <div class=\"brand-title\">" + escapeHtml(fromName) + "</div>"
                + "    </div>"
                + "    <div class=\"content\">"
                + "      <div class=\"greeting\">Xin chào <strong>" + escapeHtml(recipientName) + "</strong>,</div>"
                + "      <p>Chúng tôi nhận được yêu cầu đổi mật khẩu cho tài khoản của bạn.</p>"
                + "      <p>Mã OTP xác nhận của bạn là:</p>"
                + "      <div class=\"otp-container\">"
                + "        <span class=\"otp-code\">" + escapeHtml(otpCode) + "</span>"
                + "      </div>"
                + "      <p class=\"notice\">Mã OTP có hiệu lực trong <strong>5 phút</strong> và chỉ được sử dụng một lần.</p>"
                + "      <p class=\"warning\">Vui lòng không chia sẻ mã OTP này với bất kỳ ai để đảm bảo an toàn cho tài khoản.</p>"
                + "      <p>Nếu bạn không thực hiện yêu cầu này, vui lòng bỏ qua email.</p>"
                + "    </div>"
                + "    <div class=\"footer\">"
                + "      <p style=\"margin: 0;\">Trân trọng,<br><strong>Đội ngũ hỗ trợ " + escapeHtml(fromName) + "</strong></p>"
                + "    </div>"
                + "  </div>"
                + "</body>"
                + "</html>";
    }

    private String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
