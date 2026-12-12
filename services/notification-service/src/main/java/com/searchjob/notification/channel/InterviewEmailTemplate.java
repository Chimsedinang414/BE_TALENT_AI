package com.searchjob.notification.channel;

import com.searchjob.notification.entity.Notification;
import java.net.URI;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/** Email-client-safe interview layout: tables, inline fallbacks, and ordinary links only. */
final class InterviewEmailTemplate {
    private InterviewEmailTemplate() {}

    static String render(Notification notification, String unsubscribeUrl) {
        Map<String, Object> data = notification.metadata;
        ZoneId zone = ZoneId.of(value(data, "timezone"));
        var start = Instant.parse(value(data, "startTime")).atZone(zone);
        var end = Instant.parse(value(data, "endTime")).atZone(zone);
        var date = DateTimeFormatter.ofPattern("EEEE, dd/MM/uuuu", Locale.forLanguageTag("vi-VN"));
        var time = DateTimeFormatter.ofPattern("HH:mm");
        String hours = time.format(start) + " – " + time.format(end);
        if (!start.toLocalDate().equals(end.toLocalDate()))
            hours = time.format(start) + " " + DateTimeFormatter.ofPattern("dd/MM/uuuu").format(start)
                    + " – " + time.format(end) + " " + DateTimeFormatter.ofPattern("dd/MM/uuuu").format(end);
        boolean online = "online".equals(value(data, "mode"));
        boolean cancelled = "interview_cancelled".equals(notification.type);
        boolean pending = "pending".equals(value(data, "invitation_status"));
        String company = value(data, "company_name");
        String action = safeUrl(notification.actionUrl);
        String meeting = safeUrl(value(data, "meeting_url"));
        StringBuilder html = new StringBuilder("""
            <!DOCTYPE html><html lang="vi"><head><meta charset="UTF-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <meta name="color-scheme" content="dark"><meta name="supported-color-schemes" content="dark">
            <style>@media only screen and (max-width:480px){.email-content{padding:24px 18px!important}.email-title{font-size:25px!important}.email-time{font-size:23px!important}.email-button{display:block!important;text-align:center!important}}</style>
            </head><body style="margin:0;padding:0;background-color:#000000;color:#ffffff;font-family:Arial,Helvetica,sans-serif;line-height:1.6">
            <table role="presentation" width="100%" cellpadding="0" cellspacing="0" bgcolor="#000000" style="background-color:#000000;color:#ffffff"><tr><td align="center">
            <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:640px;margin:0 auto"><tr><td class="email-content" style="padding:36px 28px">
            <div style="font-size:23px;font-weight:700;color:#ffffff;padding-bottom:18px;border-bottom:3px solid #8260ed">TalentAI <span style="font-weight:400;color:#ffffff">Platform</span></div>
            """);
        html.append("<h1 class=\"email-title\" style=\"font-size:30px;line-height:1.3;margin:26px 0 10px;color:#ffffff\">")
                .append(escape(notification.subject)).append("</h1>");
        String logo = safeUrl(value(data, "company_logo_url"));
        html.append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:0 0 24px;color:#ffffff\"><tr>");
        if (!logo.isBlank())
            html.append("<td width=\"56\" style=\"padding-right:12px;vertical-align:middle\"><img src=\"")
                    .append(escape(logo)).append("\" alt=\"Logo ").append(escape(company))
                    .append("\" width=\"44\" height=\"44\" style=\"display:block;width:44px;height:44px;object-fit:contain;border-radius:8px;background-color:#ffffff;border:1px solid #333333\"></td>");
        html.append("<td style=\"vertical-align:middle;color:#ffffff\">Công ty: ").append(escape(company)).append("</td></tr></table>");
        html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background-color:#111111;border:1px solid #8260ed;border-radius:16px\"><tr><td style=\"padding:22px\">");
        if (!value(data, "round").isBlank())
            html.append("<div style=\"color:#ffffff;margin-bottom:14px\">Vòng: <span style=\"color:#ffffff;font-weight:700\">").append(escape(value(data, "round"))).append("</span></div>");
        html.append("<div class=\"email-time\" style=\"font-size:27px;line-height:1.3;font-weight:700;color:#ffffff\">").append(escape(hours)).append("</div>")
                .append("<div style=\"font-size:17px;color:#ffffff;margin-top:6px\">").append(escape(date.format(start))).append("</div>")
                .append("<div style=\"font-size:13px;color:#ffffff;margin-top:4px\">GMT").append(escape(start.getOffset().getId().replace("Z", "+00:00")))
                .append(" · ").append(escape(zone.getId())).append("</div>")
                .append("<p style=\"margin:20px 0 10px;color:#ffffff\">Hình thức: <strong>").append(online ? "Trực tuyến" : "Trực tiếp").append("</strong></p>");
        if (online && !meeting.isBlank() && !cancelled) {
            html.append("<div style=\"padding:14px;background-color:#181818;border:1px solid #333333;border-radius:10px;word-break:break-all;overflow-wrap:anywhere\"><a href=\"")
                    .append(escape(meeting)).append("\" style=\"color:#ffffff;text-decoration:underline\">").append(escape(meeting)).append("</a></div>");
            html.append("<div style=\"margin-top:16px\">").append(button(meeting, "Tham gia phỏng vấn", false)).append("</div>");
        } else if (!online) {
            html.append("<div style=\"padding:14px;background-color:#181818;border-radius:10px;color:#ffffff;overflow-wrap:anywhere\">").append(multiline(value(data, "location"))).append("</div>");
        }
        html.append("</td></tr></table>");
        String previous = value(data, "previousSchedule");
        if (!previous.isBlank())
            html.append(section("Thông tin thay đổi", multiline(previous.replace("\n\nThông tin hiện tại:\n", ""))));
        String message = value(data, "message");
        if (cancelled) html.append(section("Lý do hủy lịch", multiline(value(data, "cancel_reason"))));
        else html.append(section("Lời nhắn từ Nhà tuyển dụng", message.isBlank()
                ? "Chào bạn, " + escape(company) + " trân trọng mời bạn tham gia buổi phỏng vấn cho vị trí " + escape(value(data, "job_title")) + "."
                : multiline(message)));
        html.append("<p style=\"color:#ffffff;margin:22px 0 16px;font-size:14px\">")
                .append(cancelled ? "Buổi phỏng vấn này đã được hủy. Việc hủy lịch không đồng nghĩa với việc từ chối hồ sơ ứng tuyển."
                        : pending ? "Vui lòng mở lịch trên TalentAI để xem thông tin mới nhất và xác nhận hoặc từ chối tham gia."
                        : "Thông tin buổi phỏng vấn đã được cập nhật. Phản hồi hiện tại của bạn được giữ nguyên.").append("</p>");
        if (!action.isBlank()) html.append(button(action, pending && !cancelled ? "Xem và xác nhận lịch" : "Xem lịch phỏng vấn", true));
        html.append("<div style=\"margin-top:30px;padding-top:18px;border-top:1px solid #333333;color:#ffffff;font-size:12px\">Email tự động từ TalentAI Platform. Vui lòng không trả lời email này.");
        String unsubscribe = safeUrl(unsubscribeUrl);
        if (!unsubscribe.isBlank()) html.append("<p><a style=\"color:#ffffff\" href=\"").append(escape(unsubscribe)).append("\">Hủy nhận email thông báo</a></p>");
        return html.append("</div></td></tr></table></td></tr></table></body></html>").toString();
    }

    private static String section(String title, String body) {
        return "<div style=\"margin-top:20px;padding:18px;background-color:#111111;border:1px solid #333333;border-radius:12px;overflow-wrap:anywhere\"><h2 style=\"margin:0 0 10px;font-size:17px;color:#ffffff\">"
                + escape(title) + "</h2><div style=\"font-size:15px;color:#ffffff\">" + body + "</div></div>";
    }
    private static String button(String url, String label, boolean primary) {
        return "<a class=\"email-button\" href=\"" + escape(url) + "\" style=\"display:inline-block;padding:13px 20px;border-radius:10px;border:1px solid #8260ed;background-color:"
                + (primary ? "#7955df" : "#181818") + ";color:#ffffff;font-size:16px;font-weight:700;text-decoration:none\">" + escape(label) + "</a>";
    }
    private static String value(Map<String, Object> data, String key) {
        Object value = data.get(key);
        return value == null ? "" : String.valueOf(value);
    }
    private static String multiline(String text) { return escape(text).replace("\n", "<br>\n"); }
    private static String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
    private static String safeUrl(String text) {
        if (text == null || text.isBlank()) return "";
        try {
            var uri = URI.create(text);
            return ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) && uri.getHost() != null && uri.getUserInfo() == null ? text : "";
        } catch (IllegalArgumentException ex) { return ""; }
    }
}
