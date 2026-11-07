package com.searchjob.notification.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.entity.NotificationChannel;
import com.searchjob.notification.entity.NotificationType;
import com.searchjob.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
public class KafkaNotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(KafkaNotificationConsumer.class);

    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    @Autowired
    public KafkaNotificationConsumer(NotificationService notificationService, ObjectMapper objectMapper) {
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
    }

    /**
     * Lắng nghe các sự kiện từ Application Service:
     * - application.created: Nộp hồ sơ mới
     * - application.status_changed: Thay đổi trạng thái hồ sơ
     * - application.withdrawn: Ứng viên hủy đơn
     */
    @KafkaListener(topics = "searchjob.application.events", groupId = "notification-consumer-group")
    public void handleApplicationEvents(String message) {
        log.info("[Kafka] Received application event: {}", message);
        try {
            JsonNode root = objectMapper.readTree(message);
            String eventType = root.has("event_type") ? root.get("event_type").asText() : "";
            JsonNode payload = root.has("payload") ? root.get("payload") : root;

            String applicationId = text(payload, "application_id");
            String applicantId = text(payload, "applicant_id");
            String applicantEmail = text(payload, "applicant_email");
            String recruiterId = text(payload, "recruiter_id", text(payload, "company_id"));
            String recruiterEmail = text(payload, "recruiter_email");
            String jobTitle = text(payload, "job_title", "vị trí tuyển dụng");

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("applicationId", applicationId);
            metadata.put("jobId", text(payload, "job_id"));

            switch (eventType) {
                case "application.created" -> {
                    // 1. Thông báo cho Ứng viên: Nộp hồ sơ thành công
                    if (!applicantId.isBlank()) {
                        notificationService.create(new CreateNotificationRequest(
                                applicantId,
                                applicantEmail,
                                NotificationType.APPLICATION_SUBMITTED.getCode(),
                                NotificationChannel.IN_APP_AND_EMAIL.getCode(),
                                "Nộp hồ sơ thành công",
                                "Bạn đã nộp đơn ứng tuyển thành công vào vị trí " + jobTitle + ".",
                                "/applications/" + applicationId,
                                metadata
                        ));
                    }
                    // 2. Thông báo cho Nhà tuyển dụng: Có ứng viên ứng tuyển mới
                    if (!recruiterId.isBlank()) {
                        notificationService.create(new CreateNotificationRequest(
                                recruiterId,
                                recruiterEmail,
                                NotificationType.RECRUITER_NEW_APPLICATION.getCode(),
                                NotificationChannel.IN_APP_AND_EMAIL.getCode(),
                                "Có ứng viên ứng tuyển mới",
                                "Vừa có ứng viên mới nộp hồ sơ ứng tuyển vào vị trí " + jobTitle + ".",
                                "/recruiter/applications/" + applicationId,
                                metadata
                        ));
                    }
                }
                case "application.status_changed" -> {
                    String newStatus = text(payload, "new_status");
                    if (!applicantId.isBlank()) {
                        notificationService.create(new CreateNotificationRequest(
                                applicantId,
                                applicantEmail,
                                NotificationType.APPLICATION_STATUS_CHANGED.getCode(),
                                NotificationChannel.IN_APP_AND_EMAIL.getCode(),
                                "Cập nhật trạng thái hồ sơ",
                                "Hồ sơ ứng tuyển vị trí " + jobTitle + " của bạn đã được cập nhật trạng thái: " + translateStatus(newStatus) + ".",
                                "/applications/" + applicationId,
                                metadata
                        ));
                    }
                }
                case "application.withdrawn" -> {
                    if (!recruiterId.isBlank()) {
                        notificationService.create(new CreateNotificationRequest(
                                recruiterId,
                                recruiterEmail,
                                NotificationType.APPLICATION_WITHDRAWN.getCode(),
                                NotificationChannel.IN_APP.getCode(),
                                "Ứng viên rút hồ sơ",
                                "Ứng viên đã chủ động rút đơn ứng tuyển vị trí " + jobTitle + ".",
                                "/recruiter/applications/" + applicationId,
                                metadata
                        ));
                    }
                }
                default -> log.debug("[Kafka] Unhandled application event type: {}", eventType);
            }
        } catch (Exception ex) {
            log.error("[Kafka] Failed to process application event: {}", ex.getMessage(), ex);
        }
    }

    /**
     * Lắng nghe các sự kiện thanh toán từ Payment Service:
     * - payment.completed: Thanh toán thành công
     * - payment.failed: Thanh toán thất bại
     */
    @KafkaListener(topics = "searchjob.payment.events", groupId = "notification-consumer-group")
    public void handlePaymentEvents(String message) {
        log.info("[Kafka] Received payment event: {}", message);
        try {
            JsonNode root = objectMapper.readTree(message);
            String eventType = root.has("event_type") ? root.get("event_type").asText() : "";
            JsonNode payload = root.has("payload") ? root.get("payload") : root;

            String userId = text(payload, "user_id", text(payload, "payer_id"));
            String userEmail = text(payload, "user_email", text(payload, "email"));
            String orderId = text(payload, "order_id");
            long amount = payload.has("amount") ? payload.get("amount").asLong(0) : 0;

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("orderId", orderId);
            metadata.put("amount", amount);

            if (userId.isBlank()) {
                log.warn("[Kafka] Payment event without user_id: {}", message);
                return;
            }

            if ("payment.completed".equalsIgnoreCase(eventType)) {
                notificationService.create(new CreateNotificationRequest(
                        userId,
                        userEmail,
                        NotificationType.PAYMENT_COMPLETED.getCode(),
                        NotificationChannel.IN_APP_AND_EMAIL.getCode(),
                        "Thanh toán thành công",
                        String.format("Giao dịch đơn hàng #%s (%,d VNĐ) của bạn đã được xác nhận thành công.", orderId, amount),
                        "/orders/" + orderId,
                        metadata
                ));
            } else if ("payment.failed".equalsIgnoreCase(eventType)) {
                notificationService.create(new CreateNotificationRequest(
                        userId,
                        userEmail,
                        NotificationType.PAYMENT_FAILED.getCode(),
                        NotificationChannel.IN_APP_AND_EMAIL.getCode(),
                        "Thanh toán thất bại",
                        String.format("Giao dịch đơn hàng #%s không thành công hoặc đã hết hạn thanh toán.", orderId),
                        "/orders/" + orderId,
                        metadata
                ));
            }
        } catch (Exception ex) {
            log.error("[Kafka] Failed to process payment event: {}", ex.getMessage(), ex);
        }
    }

    /**
     * Lắng nghe các lệnh gửi thông báo trực tiếp qua topic notification commands:
     */
    @KafkaListener(topics = "searchjob.notification.commands", groupId = "notification-consumer-group")
    public void handleNotificationCommands(String message) {
        log.info("[Kafka] Received notification command: {}", message);
        try {
            JsonNode root = objectMapper.readTree(message);
            String recipientId = text(root, "recipient_id");
            String recipientEmail = text(root, "recipient_email");
            String type = text(root, "type", NotificationType.SYSTEM.getCode());
            String channel = text(root, "channel", NotificationChannel.IN_APP.getCode());
            String subject = text(root, "subject", "Thông báo mới");
            String body = text(root, "body", "");
            String actionUrl = text(root, "action_url");

            if (!recipientId.isBlank() && !body.isBlank()) {
                notificationService.create(new CreateNotificationRequest(
                        recipientId,
                        recipientEmail,
                        type,
                        channel,
                        subject,
                        body,
                        actionUrl,
                        null
                ));
            }
        } catch (Exception ex) {
            log.error("[Kafka] Failed to process notification command: {}", ex.getMessage(), ex);
        }
    }

    private String text(JsonNode node, String fieldName) {
        return text(node, fieldName, "");
    }

    private String text(JsonNode node, String fieldName, String fallback) {
        if (node != null && node.has(fieldName) && !node.get(fieldName).isNull()) {
            return node.get(fieldName).asText();
        }
        return fallback;
    }

    private String translateStatus(String status) {
        if (status == null) return "Đang xử lý";
        return switch (status.toLowerCase()) {
            case "reviewing" -> "Đang xem xét";
            case "shortlisted" -> "Duyệt hồ sơ (Shortlisted)";
            case "interview_scheduled" -> "Đã lên lịch phỏng vấn";
            case "offered" -> "Gửi thư mời nhận việc (Offer)";
            case "hired" -> "Trúng tuyển";
            case "rejected" -> "Chưa phù hợp (Từ chối)";
            case "withdrawn" -> "Đã rút hồ sơ";
            default -> status;
        };
    }
}

