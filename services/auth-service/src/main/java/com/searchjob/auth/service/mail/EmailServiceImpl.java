package com.searchjob.auth.service.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

@Service
public class EmailServiceImpl implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailServiceImpl.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String frontendUrl;
    private final String fromEmail;
    private final String fromName;

    public EmailServiceImpl(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${app.frontend-url:http://localhost:3000}") String frontendUrl,
            @Value("${app.mail.from:noreply@talentai.vn}") String fromEmail,
            @Value("${app.mail.from-name:TalentAI Platform}") String fromName
    ) {
        this.mailSenderProvider = mailSenderProvider;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
        this.fromEmail = fromEmail;
        this.fromName = fromName;
    }

    @Override
    public void sendPasswordResetEmail(String recipientEmail, String recipientName, String resetToken) {
        String resetUrl = frontendUrl + "/reset-password?token=" + resetToken;
        String safeName = (recipientName != null && !recipientName.isBlank()) ? recipientName.trim() : "Quý khách";

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("[EmailService] JavaMailSender is not configured. Simulating email dispatch.");
            log.warn("[EmailService] Password reset link for [{}]: {}", recipientEmail, resetUrl);
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED, StandardCharsets.UTF_8.name());

            try {
                helper.setFrom(fromEmail, fromName);
            } catch (UnsupportedEncodingException e) {
                helper.setFrom(fromEmail);
            }

            helper.setTo(recipientEmail);
            helper.setSubject("Yêu cầu đặt lại mật khẩu - TalentAI Platform");

            String htmlBody = buildPasswordResetHtml(safeName, resetUrl);
            helper.setText(htmlBody, true);

            mailSender.send(message);
            log.info("[EmailService] Password reset email successfully dispatched to {}", recipientEmail);
        } catch (MessagingException | RuntimeException ex) {
            log.error("[EmailService] Failed to send password reset email to {}: {}. Fallback reset URL: {}",
                    recipientEmail, ex.getMessage(), resetUrl);
        }
    }

    public String buildPasswordResetHtml(String recipientName, String resetUrl) {
        return "<!DOCTYPE html>"
                + "<html lang=\"vi\">"
                + "<head>"
                + "  <meta charset=\"UTF-8\">"
                + "  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">"
                + "  <title>Đặt lại mật khẩu TalentAI</title>"
                + "  <style>"
                + "    body { margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif; background-color: #f4f6f9; color: #1e293b; }"
                + "    .container { max-width: 600px; margin: 30px auto; background-color: #ffffff; border-radius: 12px; overflow: hidden; box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.05), 0 2px 4px -1px rgba(0, 0, 0, 0.03); border: 1px solid #e2e8f0; }"
                + "    .header { background: linear-gradient(135deg, #2563eb, #1d4ed8); padding: 32px 24px; text-align: center; color: #ffffff; }"
                + "    .brand-title { margin: 0; font-size: 26px; font-weight: 700; letter-spacing: -0.5px; }"
                + "    .brand-sub { margin-top: 6px; font-size: 14px; opacity: 0.9; }"
                + "    .content { padding: 32px 28px; line-height: 1.6; font-size: 15px; }"
                + "    .greeting { font-size: 17px; font-weight: 600; margin-bottom: 16px; color: #0f172a; }"
                + "    .btn-container { text-align: center; margin: 32px 0; }"
                + "    .btn { display: inline-block; background-color: #2563eb; color: #ffffff !important; text-decoration: none; padding: 14px 32px; border-radius: 8px; font-size: 15px; font-weight: 600; box-shadow: 0 4px 12px rgba(37, 99, 235, 0.25); transition: background-color 0.2s; }"
                + "    .warning-box { background-color: #fef3c7; border-left: 4px solid #f59e0b; padding: 14px 16px; border-radius: 6px; margin: 24px 0; font-size: 14px; color: #92400e; }"
                + "    .fallback-link { word-break: break-all; color: #2563eb; font-size: 13px; background-color: #f8fafc; padding: 10px 14px; border-radius: 6px; border: 1px solid #e2e8f0; display: block; margin-top: 8px; }"
                + "    .footer { background-color: #f8fafc; padding: 20px 24px; text-align: center; font-size: 13px; color: #64748b; border-top: 1px solid #e2e8f0; }"
                + "  </style>"
                + "</head>"
                + "<body>"
                + "  <div class=\"container\">"
                + "    <div class=\"header\">"
                + "      <div class=\"brand-title\">TalentAI Platform</div>"
                + "      <div class=\"brand-sub\">Nền tảng tuyển dụng & kết nối việc làm thông minh</div>"
                + "    </div>"
                + "    <div class=\"content\">"
                + "      <div class=\"greeting\">Xin chào " + escapeHtml(recipientName) + ",</div>"
                + "      <p>Chúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản của bạn trên nền tảng <strong>TalentAI</strong>.</p>"
                + "      <p>Để hoàn tất việc đặt lại mật khẩu, vui lòng nhấn vào nút bên dưới:</p>"
                + "      <div class=\"btn-container\">"
                + "        <a href=\"" + resetUrl + "\" class=\"btn\" target=\"_blank\">Đặt lại mật khẩu</a>"
                + "      </div>"
                + "      <div class=\"warning-box\">"
                + "        <strong>Lưu ý bảo mật:</strong>"
                + "        <ul style=\"margin: 6px 0 0 0; padding-left: 18px;\">"
                + "          <li>Liên kết này chỉ có hiệu lực trong <strong>15 phút</strong> kể từ khi yêu cầu được gửi.</li>"
                + "          <li>Nếu bạn không yêu cầu đặt lại mật khẩu, bạn hoàn toàn có thể bỏ qua email này. Tài khoản của bạn vẫn an toàn.</li>"
                + "        </ul>"
                + "      </div>"
                + "      <p style=\"font-size: 13px; color: #64748b;\">Nếu nút trên không mở được, bạn có thể sao chép và dán liên kết sau vào trình duyệt:</p>"
                + "      <a href=\"" + resetUrl + "\" class=\"fallback-link\">" + resetUrl + "</a>"
                + "    </div>"
                + "    <div class=\"footer\">"
                + "      <p style=\"margin: 0;\">© " + java.time.Year.now().getValue() + " TalentAI Platform. Mọi quyền được bảo lưu.</p>"
                + "      <p style=\"margin: 4px 0 0 0;\">Email tự động, vui lòng không phản hồi trực tiếp vào địa chỉ này.</p>"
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

