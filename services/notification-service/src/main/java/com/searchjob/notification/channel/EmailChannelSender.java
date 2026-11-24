package com.searchjob.notification.channel;

import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.NotificationChannel;
import com.searchjob.notification.service.EmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Email delivery channel sender implementing the strategy pattern.
 */
@Component
public class EmailChannelSender implements NotificationChannelSender {

    private static final Logger log = LoggerFactory.getLogger(EmailChannelSender.class);
    private final EmailService emailService;

    public EmailChannelSender(EmailService emailService) {
        this.emailService = emailService;
    }

    @Override
    public boolean supports(NotificationChannel channel) {
        return channel == NotificationChannel.EMAIL || channel == NotificationChannel.IN_APP_AND_EMAIL;
    }

    @Override
    public void send(Notification notification) {
        if (notification.recipientEmail == null || notification.recipientEmail.isBlank()) {
            log.warn("[EmailChannel] Recipient email is blank, skipping email dispatch: id={}", notification.id);
            return;
        }

        String htmlContent = buildEmailTemplate(notification.subject, notification.body, notification.actionUrl);
        emailService.sendEmail(notification.recipientEmail, notification.subject, htmlContent);
        log.info("[EmailChannel] Dispatched email notification to: {}", notification.recipientEmail);
    }

    public static String buildEmailTemplate(String subject, String body, String actionUrl) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html><head><meta charset='UTF-8'>");
        sb.append("<style>body{font-family:Arial,sans-serif;color:#333;line-height:1.6;}");
        sb.append(".container{max-width:600px;margin:20px auto;border:1px solid #e0e0e0;border-radius:8px;padding:24px;}");
        sb.append(".header{border-bottom:2px solid #0056b3;padding-bottom:12px;margin-bottom:16px;}");
        sb.append(".btn{display:inline-block;padding:10px 20px;background-color:#0056b3;color:#fff;text-decoration:none;border-radius:4px;margin-top:16px;}");
        sb.append(".footer{margin-top:24px;font-size:12px;color:#888;border-top:1px solid #eee;padding-top:12px;}");
        sb.append("</style></head><body>");
        sb.append("<div class='container'>");
        sb.append("<div class='header'><h2 style='color:#0056b3;margin:0;'>TalentAI Platform</h2></div>");
        sb.append("<h3>").append(escapeHtml(subject)).append("</h3>");
        sb.append("<p>").append(escapeHtml(body)).append("</p>");
        if (actionUrl != null && !actionUrl.isBlank()) {
            sb.append("<p><a class='btn' href='").append(escapeHtml(actionUrl)).append("'>Xem chi tiết trên hệ thống</a></p>");
        }
        sb.append("<div class='footer'>");
        sb.append("<p>Đây là email thông báo tự động từ TalentAI Platform. Vui lòng không trả lời thư này.</p>");
        sb.append("</div></div></body></html>");
        return sb.toString();
    }

    private static String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
