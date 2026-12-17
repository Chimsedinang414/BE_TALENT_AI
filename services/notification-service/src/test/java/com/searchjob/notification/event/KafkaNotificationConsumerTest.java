package com.searchjob.notification.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.notification.channel.EmailChannelSender;
import com.searchjob.notification.domain.port.in.NotificationUseCase;
import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.dto.NotificationListResponse;
import com.searchjob.notification.dto.NotificationResponse;
import com.searchjob.notification.entity.Notification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaNotificationConsumerTest {

    private CapturingNotificationService notificationService;
    private KafkaNotificationConsumer consumer;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        notificationService = new CapturingNotificationService();
        objectMapper = new ObjectMapper();
        consumer = new KafkaNotificationConsumer(notificationService, objectMapper);
    }

    private CreateNotificationRequest statusChange(String note) {
        var event = objectMapper.createObjectNode().put("event_type", "application.status_changed");
        var payload = event.putObject("payload").put("application_id", "app-123")
                .put("applicant_id", "user-456").put("applicant_email", "candidate@example.com")
                .put("job_title", "Java Developer").put("new_status", "reviewing");
        if (note != null) payload.put("note", note);
        consumer.handleApplicationEvents(event.toString());
        assertThat(notificationService.createdRequests).hasSize(1);
        return notificationService.createdRequests.get(0);
    }

    @Test
    void includesRecruiterFeedbackInAppAndEscapesItInEmail() {
        var request = statusChange("  Cảm ơn bạn!\nVui lòng xem <b>CV</b>.  ");
        assertThat(request.channel()).isEqualTo("in_app_and_email");
        assertThat(request.recipientEmail()).isEqualTo("candidate@example.com");
        assertThat(request.body()).endsWith("\n\nLời nhắn từ nhà tuyển dụng:\nCảm ơn bạn!\nVui lòng xem <b>CV</b>.");
        String html = EmailChannelSender.buildEmailTemplate(request.subject(), request.body(), request.actionUrl());
        assertThat(html).contains("Lời nhắn từ nhà tuyển dụng:", "Cảm ơn bạn!<br>\nVui lòng xem &lt;b&gt;CV&lt;/b&gt;.")
                .doesNotContain("<b>CV</b>");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  \n ", " [DIRECT_HIRE_CONFIRMED] confidential", "Interview invitation sent"})
    void keepsOriginalBodyForMissingOrInternalNotes(String note) {
        assertThat(statusChange(note).body()).isEqualTo(
                "Hồ sơ ứng tuyển vị trí Java Developer của bạn đã được cập nhật trạng thái: Đang xem xét.");
    }

    @Test
    @DisplayName("When Kafka event has no event_id, metadata must NOT contain empty string eventId [Fix H-02]")
    void should_not_put_empty_event_id_in_metadata() {
        String messageWithoutEventId = """
                {
                    "event_type": "application.created",
                    "payload": {
                        "application_id": "app-123",
                        "applicant_id": "user-456",
                        "applicant_email": "user@test.com",
                        "job_title": "Backend Engineer",
                        "job_id": "job-789"
                    }
                }
                """;

        consumer.handleApplicationEvents(messageWithoutEventId);

        assertThat(notificationService.createdRequests).isNotEmpty();
        CreateNotificationRequest request = notificationService.createdRequests.get(0);
        Map<String, Object> metadata = request.metadata();
        assertThat(metadata).isNotNull();
        // Crucial fix H-02: metadata must not contain eventId with empty string
        assertThat(metadata.get("eventId")).isNull();
    }

    @Test
    @DisplayName("When Kafka event contains event_id, metadata includes eventId")
    void should_include_event_id_when_present() {
        String eventId = UUID.randomUUID().toString();
        String messageWithEventId = """
                {
                    "event_type": "application.created",
                    "event_id": "%s",
                    "payload": {
                        "application_id": "app-123",
                        "applicant_id": "user-456",
                        "applicant_email": "user@test.com",
                        "job_title": "Backend Engineer",
                        "job_id": "job-789"
                    }
                }
                """.formatted(eventId);

        consumer.handleApplicationEvents(messageWithEventId);

        assertThat(notificationService.createdRequests).isNotEmpty();
        CreateNotificationRequest request = notificationService.createdRequests.get(0);
        assertThat(request.metadata().get("eventId")).isEqualTo(eventId);
    }

    @Test
    @DisplayName("subscription.activated creates invoice notification and email when activation succeeds")
    void should_handle_subscription_activated_event() {
        String eventId = UUID.randomUUID().toString();
        String message = """
                {
                  "event_id": "%s",
                  "event_type": "subscription.activated",
                  "payload": {
                    "subscription_id": "f57d6a80-172c-4c54-a3f7-e7756ac0dacf",
                    "order_id": "d55a541d-f7bb-4b3b-b88e-75c4a4b97fc4",
                    "user_id": "user-123",
                    "user_email": "recruiter@example.com",
                    "plan_code": "BASIC",
                    "plan_name": "Gói Tiêu Chuẩn",
                    "amount": 499000,
                    "currency": "VND"
                  }
                }
                """.formatted(eventId);

        consumer.handleSubscriptionEvents(message);

        assertThat(notificationService.createdRequests).hasSize(1);
        CreateNotificationRequest request = notificationService.createdRequests.get(0);
        assertThat(request.recipientEmail()).isEqualTo("recruiter@example.com");
        assertThat(request.type()).isEqualTo("subscription_activated");
        assertThat(request.channel()).isEqualTo("in_app_and_email");
        assertThat(request.body()).contains("Hóa đơn").contains("499").contains("VND");
        assertThat(request.metadata()).containsEntry("invoiceType", "SUBSCRIPTION_ACTIVATION");
        assertThat(request.metadata()).containsEntry("eventId", eventId);
    }

    static class CapturingNotificationService implements NotificationUseCase {
        List<CreateNotificationRequest> createdRequests = new ArrayList<>();

        @Override
        public Notification create(CreateNotificationRequest request) {
            createdRequests.add(request);
            Notification n = new Notification();
            n.id = UUID.randomUUID().toString();
            n.recipientId = request.recipientId();
            n.subject = request.subject();
            n.body = request.body();
            return n;
        }

        @Override
        public NotificationListResponse getNotifications(String recipientId, Boolean unreadOnly, int page, int size) {
            return null;
        }

        @Override
        public long getUnreadCount(String recipientId) {
            return 0;
        }

        @Override
        public NotificationResponse markAsRead(String recipientId, String id) {
            return null;
        }

        @Override
        public long markAllAsRead(String recipientId) {
            return 0;
        }
    }
}
