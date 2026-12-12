package com.searchjob.notification.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.searchjob.notification.domain.port.in.NotificationUseCase;
import com.searchjob.notification.dto.CreateNotificationRequest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Translates application-owned interview events into existing durable notification/email delivery. */
public final class InterviewNotificationHandler {
    private final NotificationUseCase notifications;
    private final String frontendUrl;
    private final java.util.function.Function<String, String> companyLogo;
    public InterviewNotificationHandler(NotificationUseCase notifications, String frontendUrl) {
        this(notifications, frontendUrl, id -> "");
    }
    public InterviewNotificationHandler(NotificationUseCase notifications, String frontendUrl, java.util.function.Function<String, String> companyLogo) {
        this.notifications = notifications;
        this.companyLogo = companyLogo;
        var uri = java.net.URI.create(frontendUrl);
        if (!Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null)
            throw new IllegalArgumentException("Invalid notification frontend URL");
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }
    public void handle(String type, JsonNode event) {
        var p = event.path("payload");
        String eventId = required(event, "event_id");
        String interviewId = required(p, "interview_id");
        String applicationId = required(p, "application_id");
        String candidate = required(p, "applicant_id");
        String recruiter = required(p, "recruiter_id");
        var metadata = new LinkedHashMap<String, Object>();
        metadata.put("eventId", eventId); metadata.put("interviewId", interviewId); metadata.put("applicationId", applicationId);
        metadata.put("jobId", required(p, "job_id")); metadata.put("invitationRevision", p.path("invitation_revision").asLong());
        metadata.put("interviewVersion", p.path("interview_version").asLong());
        for (String field : List.of("company_name", "job_title", "round", "mode", "meeting_url", "location", "message", "invitation_status", "cancel_reason"))
            metadata.put(field, text(p, field));
        metadata.put("startTime", text(p, "start_time")); metadata.put("endTime", text(p, "end_time"));
        metadata.put("timezone", text(p, "timezone"));
        if (!type.equals("interview.responded")) {
            String logo = text(p, "company_logo_url");
            if (logo.isBlank()) logo = companyLogo.apply(text(p, "company_id"));
            metadata.put("company_logo_url", logo);
        }
        String title = text(p, "job_title");
        String subject;
        String code;
        String body;
        String recipient = candidate;
        String email = text(p, "applicant_email");
        String channel = "in_app_and_email";
        String action = "/candidate/applications/" + applicationId + "?interviewId=" + interviewId;
        switch (type) {
            case "interview.invited", "interview.rescheduled" -> {
                subject = type.equals("interview.invited") ? "Lời mời phỏng vấn: " + title : "Cập nhật lịch phỏng vấn: " + title;
                code = type.equals("interview.invited") ? "interview_invited" : "interview_updated";
                var zone = ZoneId.of(required(p, "timezone"));
                var format = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm XXX").withZone(zone);
                String start = format.format(Instant.parse(required(p, "start_time")));
                String end = format.format(Instant.parse(required(p, "end_time")));
                metadata.put("startTime", required(p, "start_time")); metadata.put("endTime", required(p, "end_time"));
                metadata.put("timezone", zone.getId());
                String previous = "";
                var old = p.path("previous_schedule");
                if (type.equals("interview.rescheduled") && old.isObject()) {
                    var oldFormat = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm XXX").withZone(ZoneId.of(required(old, "timezone")));
                    previous = "Thông tin trước thay đổi:\nBắt đầu: " + oldFormat.format(Instant.parse(required(old, "startTime")))
                            + "\nKết thúc: " + oldFormat.format(Instant.parse(required(old, "endTime")))
                            + "\nVòng: " + text(old, "round") + "\nHình thức: " + text(old, "mode")
                            + "\nLink/địa điểm: " + (text(old, "mode").equals("online") ? text(old, "meetingUrl") : text(old, "location"))
                            + "\n\nThông tin hiện tại:\n";
                }
                metadata.put("previousSchedule", previous);
                body = previous + "Công ty: " + text(p, "company_name") + "\nVị trí: " + title + "\nVòng: " + text(p, "round")
                        + "\nBắt đầu: " + start + "\nKết thúc: " + end + "\nMúi giờ: " + zone.getId()
                        + (text(p, "mode").equals("online") ? "\nHình thức: Online\nLink họp: " + required(p, "meeting_url")
                                : "\nHình thức: Trực tiếp\nĐịa điểm: " + required(p, "location"))
                        + "\nLời nhắn: " + text(p, "message") + "\nPhiên lời mời: " + p.path("invitation_revision").asLong()
                        + (text(p, "invitation_status").equals("pending") ? "\nVui lòng mở hồ sơ trên TalentAI để xác nhận hoặc từ chối lịch này."
                                : "\nThông tin buổi phỏng vấn đã được cập nhật; phản hồi của bạn được giữ nguyên.");
            }
            case "interview.cancelled" -> {
                subject = "Hủy lịch phỏng vấn: " + title; code = "interview_cancelled";
                var format = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm XXX").withZone(ZoneId.of(required(p, "timezone")));
                body = "Buổi phỏng vấn cho vị trí " + title + " đã được hủy.\nVòng: " + text(p, "round")
                        + "\nThời gian: " + format.format(Instant.parse(required(p, "start_time")))
                        + " - " + format.format(Instant.parse(required(p, "end_time")))
                        + "\nLý do: " + required(p, "cancel_reason")
                        + "\nViệc hủy lịch không đồng nghĩa với việc từ chối hồ sơ.";
            }
            case "interview.responded" -> {
                subject = "Ứng viên phản hồi lịch phỏng vấn: " + title; code = "interview_response";
                recipient = recruiter; email = null; channel = "in_app";
                action = "/recruiter/interviews/" + interviewId;
                String response = required(p, "invitation_status");
                body = text(p, "candidate_name") + (response.equals("accepted") ? " đã xác nhận tham gia." : " không thể tham gia.")
                        + "\nVị trí: " + title + "\nLý do: " + text(p, "decline_reason");
            }
            default -> throw new IllegalArgumentException("Unsupported interview notification event");
        }
        notifications.create(new CreateNotificationRequest(recipient, email, code, channel, subject, body, frontendUrl + action, metadata));
    }
    private static String text(JsonNode node, String field) { return node.path(field).asText(""); }
    private static String required(JsonNode node, String field) {
        String value = text(node, field);
        if (value.isBlank()) throw new IllegalArgumentException("Missing interview event field: " + field);
        return value;
    }
}
