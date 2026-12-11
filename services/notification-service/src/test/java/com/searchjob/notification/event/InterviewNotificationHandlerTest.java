package com.searchjob.notification.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.notification.domain.port.in.NotificationUseCase;
import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.channel.EmailChannelSender;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class InterviewNotificationHandlerTest {
    final ObjectMapper mapper = new ObjectMapper();
    final NotificationUseCase notifications = mock(NotificationUseCase.class);
    String event(String type) { return """
        {"event_id":"event-1","event_type":"%s","payload":{
        "interview_id":"interview-1","application_id":"app-1","job_id":"job-1","applicant_id":"candidate-1",
        "recruiter_id":"recruiter-1","applicant_email":"candidate@example.test","job_title":"Kế toán","company_name":"QA Company",
        "candidate_name":"Candidate","round":"Vòng chuyên môn","start_time":"2027-01-15T02:00:00Z",
        "end_time":"2027-01-15T03:00:00Z","timezone":"Asia/Ho_Chi_Minh","mode":"online",
        "meeting_url":"https://meet.example.test/room","message":"Chuẩn bị CV <script>","interviewers":["HR"],
        "invitation_status":"pending","invitation_revision":2,"interview_version":3,"cancel_reason":"Đổi kế hoạch",
        "previous_schedule":{"startTime":"2027-01-14T02:00:00Z","endTime":"2027-01-14T03:00:00Z","timezone":"Asia/Ho_Chi_Minh","mode":"offline","location":"Old office","round":"HR"},
        "resultNote":"PRIVATE"}}
        """.formatted(type); }
    CreateNotificationRequest consume(String type) throws Exception {
        new KafkaNotificationConsumer(notifications, mapper).handleApplicationEvents(event(type));
        var captured = ArgumentCaptor.forClass(CreateNotificationRequest.class);
        verify(notifications).create(captured.capture()); return captured.getValue();
    }
    @Test void invitationEnqueuesEmailAndInAppWithLocalTimesAndSafeDeepLink() throws Exception {
        var request = consume("interview.invited");
        assertThat(request.channel()).isEqualTo("in_app_and_email"); assertThat(request.recipientEmail()).isEqualTo("candidate@example.test");
        assertThat(request.body()).contains("QA Company", "15/01/2027 09:00 +07:00", "15/01/2027 10:00 +07:00", "Asia/Ho_Chi_Minh", "https://meet.example.test/room");
        assertThat(request.body()).doesNotContain("PRIVATE", "Người phỏng vấn"); assertThat(request.actionUrl()).startsWith("http://localhost:3000/candidate/applications/app-1");
        assertThat(request.metadata()).containsEntry("eventId", "event-1").containsEntry("invitationRevision", 2L);
        String html = EmailChannelSender.buildEmailTemplate(request.subject(), request.body(), request.actionUrl());
        assertThat(html).contains("<br>", "&lt;script&gt;").doesNotContain("<script>");
    }
    @Test void brandedEmailOmitsInterviewersAndUsesSafeLinksAndEscapedMessage() throws Exception {
        var request = consume("interview.invited");
        var notification = notification(request);
        String html = EmailChannelSender.buildNotificationTemplate(notification, "https://talentai.me/unsubscribe?token=test");
        assertThat(html).contains("#000000", "color:#ffffff", "#8260ed", "09:00 – 10:00", "15/01/2027", "Asia/Ho_Chi_Minh",
                "Xem và xác nhận lịch", "Tham gia phỏng vấn", "https://meet.example.test/room", "&lt;script&gt;", "Hủy nhận email");
        assertThat(html).doesNotContain("Người phỏng vấn", "PRIVATE", "<script>", "Đổi lịch phỏng vấn", "Phiên lời mời");
        notification.metadata.put("meeting_url", "javascript:alert(1)");
        notification.actionUrl = "javascript:alert(2)";
        assertThat(EmailChannelSender.buildNotificationTemplate(notification, "javascript:alert(3)")).doesNotContain("javascript:");
    }
    @Test void offlineUpdateKeepsPreviousScheduleAndExistingResponseWithoutMeetingButton() throws Exception {
        var request = consume("interview.rescheduled");
        var notification = notification(request);
        notification.metadata.put("mode", "offline");
        notification.metadata.put("location", "Tầng 3 <Văn phòng>");
        notification.metadata.put("invitation_status", "accepted");
        String html = EmailChannelSender.buildNotificationTemplate(notification, null);
        assertThat(html).contains("Thông tin thay đổi", "14/01/2027", "Old office", "Tầng 3 &lt;Văn phòng&gt;", "Phản hồi hiện tại của bạn được giữ nguyên", "Xem lịch phỏng vấn");
        assertThat(html).doesNotContain("Tham gia phỏng vấn", "Xem và xác nhận lịch", "Người phỏng vấn", "PRIVATE");
    }
    private com.searchjob.notification.entity.Notification notification(CreateNotificationRequest request) {
        var n = new com.searchjob.notification.entity.Notification();
        n.type = request.type(); n.subject = request.subject(); n.body = request.body(); n.actionUrl = request.actionUrl();
        n.metadata = new java.util.LinkedHashMap<>(request.metadata());
        return n;
    }
    @Test void changedScheduleShowsPreviousAndCurrentDetails() throws Exception {
        var request = consume("interview.rescheduled");
        assertThat(request.type()).isEqualTo("interview_updated");
        assertThat(request.body()).contains("Thông tin trước thay đổi", "14/01/2027 09:00 +07:00", "Old office", "Thông tin hiện tại", "15/01/2027 09:00 +07:00");
    }
    @Test void cancellationNotifiesCandidateWithoutAssessment() throws Exception {
        var r = consume("interview.cancelled"); assertThat(r.channel()).isEqualTo("in_app_and_email"); assertThat(r.body()).contains("Đổi kế hoạch").doesNotContain("PRIVATE");
        String html = EmailChannelSender.buildNotificationTemplate(notification(r), null);
        assertThat(html).contains("#000000", "color:#ffffff", "Lý do hủy lịch", "Đổi kế hoạch", "Xem lịch phỏng vấn");
        assertThat(html).doesNotContain("Tham gia phỏng vấn", "Xem và xác nhận lịch", "https://meet.example.test/room", "Người phỏng vấn");
    }
    @Test void companyLogoIsOptionalEscapedAndDoesNotIncludeInterviewers() throws Exception {
        new InterviewNotificationHandler(notifications, "https://talentai.me", id -> "https://images.example.test/logo.png?a=1&b=2")
                .handle("interview.invited", mapper.readTree(event("interview.invited")));
        var captured = ArgumentCaptor.forClass(CreateNotificationRequest.class);
        verify(notifications).create(captured.capture());
        var n = notification(captured.getValue());
        assertThat(EmailChannelSender.buildNotificationTemplate(n, null))
                .contains("<img", "logo.png?a=1&amp;b=2", "alt=\"Logo QA Company\"")
                .doesNotContain("Người phỏng vấn");
        n.metadata.remove("company_logo_url");
        assertThat(EmailChannelSender.buildNotificationTemplate(n, null)).doesNotContain("<img");
        n.metadata.put("company_logo_url", "javascript:alert(1)");
        assertThat(EmailChannelSender.buildNotificationTemplate(n, null)).doesNotContain("<img", "javascript:");
    }
    @Test void interviewDigestKeepsBlackBackgroundAndReadableSectionLabels() throws Exception {
        var r = consume("interview.cancelled");
        var delivery = new com.searchjob.notification.entity.EmailDelivery();
        delivery.notificationType = r.type();
        delivery.htmlBody = EmailChannelSender.buildNotificationTemplate(notification(r), null);
        String html = EmailChannelSender.buildDigestTemplate(java.util.List.of(delivery));
        assertThat(html).contains("bgcolor='#000000'", "color:#ffffff", "Hủy lịch phỏng vấn");
        assertThat(html).doesNotContain("<h3>interview_cancelled</h3>");
    }
    @Test void responseNotifiesRecruiterOnly() throws Exception {
        var r = consume("interview.responded"); assertThat(r.recipientId()).isEqualTo("recruiter-1"); assertThat(r.channel()).isEqualTo("in_app"); assertThat(r.type()).isEqualTo("interview_response");
    }
    @Test void malformedEventFailsForKafkaRetryInsteadOfSilentlyDroppingInvitation() throws Exception {
        var e = mapper.readTree(event("interview.invited")); ((com.fasterxml.jackson.databind.node.ObjectNode)e).remove("event_id");
        assertThatThrownBy(() -> new InterviewNotificationHandler(notifications, "https://talentai.me").handle("interview.invited", e)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(notifications);
    }
}
