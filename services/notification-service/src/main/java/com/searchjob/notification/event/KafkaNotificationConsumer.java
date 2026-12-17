package com.searchjob.notification.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.notification.adapter.out.auth.RecruiterEmailClient;
import com.searchjob.notification.domain.port.in.NotificationUseCase;
import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.entity.NotificationChannel;
import com.searchjob.notification.entity.NotificationType;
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

    private final NotificationUseCase notificationService;
    private final ObjectMapper objectMapper;

    @org.springframework.beans.factory.annotation.Value("${notification.frontend-url:http://localhost:3000}")
    private String frontendUrl = "http://localhost:3000";

    @Autowired(required = false)
    private com.searchjob.notification.adapter.out.company.CompanyBrandingClient companyBranding;

    @Autowired
    private RecruiterEmailClient recruiterEmails;

    @Autowired
    public KafkaNotificationConsumer(NotificationUseCase notificationService, ObjectMapper objectMapper) {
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
        try {
            JsonNode root = objectMapper.readTree(message);
            String eventType = text(root, "event_type", text(root, "eventType"));
            JsonNode payload = root.has("payload") ? root.get("payload") : root;

            String applicationId = text(payload, "application_id", text(payload, "applicationId"));
            String applicantId = text(payload, "applicant_id", text(payload, "applicantId"));
            String applicantEmail = text(payload, "applicant_email", text(payload, "applicantEmail"));
            String recruiterId = text(payload, "recruiter_id", text(payload, "recruiterUserId"));
            String recruiterEmail = text(payload, "recruiter_email", text(payload, "recruiterEmail"));
            String jobTitle = text(payload, "job_title", text(payload, "jobTitle", "vị trí tuyển dụng"));

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("applicationId", applicationId);
            metadata.put("jobId", text(payload, "job_id"));
            putEventIdIfPresent(metadata, text(root, "event_id", text(root, "eventId")));

            switch (eventType) {
                case "interview.invited", "interview.rescheduled", "interview.cancelled", "interview.responded" ->
                    new InterviewNotificationHandler(notificationService, frontendUrl,
                            companyBranding == null ? id -> "" : companyBranding::logoUrl).handle(eventType, root);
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
                    if (!recruiterId.isBlank() && !recruiterId.equals(applicantId)) {
                        String name = text(payload, "applicant_name").strip();
                        String applicant = name.isBlank() ? "Một ứng viên" : name;
                        if (recruiterEmail.isBlank() && recruiterEmails != null) {
                            recruiterEmail = recruiterEmails.lookup(recruiterId);
                        }
                        notificationService.create(new CreateNotificationRequest(
                                recruiterId,
                                recruiterEmail,
                                NotificationType.RECRUITER_NEW_APPLICATION.getCode(),
                                (recruiterEmail.isBlank() ? NotificationChannel.IN_APP : NotificationChannel.IN_APP_AND_EMAIL).getCode(),
                                "Có ứng viên ứng tuyển mới",
                                applicant + " vừa nộp hồ sơ ứng tuyển vào vị trí " + jobTitle + ".",
                                frontendUrl.replaceAll("/+$", "") + "/recruiter/candidates/" + applicationId,
                                metadata
                        ));
                    }
                }
                case "application.status_changed" -> {
                    String newStatus = text(payload, "new_status");
                    metadata.put("applicationStatus", newStatus);
                    if (!applicantId.isBlank()) {
                        notificationService.create(new CreateNotificationRequest(
                                applicantId,
                                applicantEmail,
                                NotificationType.APPLICATION_STATUS_CHANGED.getCode(),
                                NotificationChannel.IN_APP_AND_EMAIL.getCode(),
                                "Cập nhật trạng thái hồ sơ",
                                applicationStatusBody(jobTitle, newStatus, payload.path("note")),
                                "/applications/" + applicationId,
                                metadata
                        ));
                    }
                }
                case "application.withdrawn" -> {
                    if (!recruiterId.isBlank() && !recruiterId.equals(applicantId)) {
                        notificationService.create(new CreateNotificationRequest(
                                recruiterId,
                                recruiterEmail,
                                NotificationType.APPLICATION_WITHDRAWN.getCode(),
                                NotificationChannel.IN_APP.getCode(),
                                "Ứng viên rút hồ sơ",
                                "Ứng viên đã chủ động rút đơn ứng tuyển vị trí " + jobTitle + ".",
                                "/recruiter/candidates/" + applicationId,
                                metadata
                        ));
                    }
                }
                default -> log.debug("[Kafka] Unhandled application event type: {}", eventType);
            }
        } catch (IllegalArgumentException ex) {
            log.error("[Kafka] Malformed or invalid application event payload: {}", ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.error("[Kafka] Failed to process application event", ex);
            throw new IllegalStateException("Failed to process application event", ex);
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
            String eventType = text(root, "event_type", text(root, "eventType"));
            JsonNode payload = root.has("payload") ? root.get("payload") : root;

            String userId = text(payload, "user_id", text(payload, "userId", text(payload, "payer_id", text(payload, "payerId"))));
            String userEmail = text(payload, "user_email", text(payload, "userEmail", text(payload, "email")));
            String orderId = text(payload, "order_id", text(payload, "orderId", text(payload, "orderCode")));
            long amount = number(payload, "amount");

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("orderId", orderId);
            metadata.put("amount", amount);
            String eventId = text(root, "event_id", text(root, "eventId"));
            if (eventId.isBlank() && !orderId.isBlank()) {
                eventId = eventType + ":" + orderId;
            }
            putEventIdIfPresent(metadata, eventId);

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
            } else if ("payment.refunded".equalsIgnoreCase(eventType)) {
                metadata.put("paymentEventType", eventType);
                notificationService.create(new CreateNotificationRequest(
                        userId,
                        userEmail,
                        NotificationType.SYSTEM.getCode(),
                        NotificationChannel.IN_APP_AND_EMAIL.getCode(),
                        "Hoàn tiền đơn hàng thành công",
                        String.format("Đơn hàng #%s (%,d VNĐ) đã được hoàn tiền thành công.", orderId, amount),
                        "/orders/" + orderId,
                        metadata
                ));
            } else if ("payment.refund_requested".equalsIgnoreCase(eventType)) {
                metadata.put("paymentEventType", eventType);
                notificationService.create(new CreateNotificationRequest(
                        userId,
                        userEmail,
                        NotificationType.SYSTEM.getCode(),
                        NotificationChannel.IN_APP_AND_EMAIL.getCode(),
                        "Yêu cầu hoàn tiền đang được xử lý",
                        String.format("Đơn hàng #%s (%,d VNĐ) đã được ghi nhận yêu cầu hoàn tiền và đang chờ đối soát.", orderId, amount),
                        "/orders/" + orderId,
                        metadata
                ));
            }
        } catch (IllegalArgumentException ex) {
            log.error("[Kafka] Malformed or invalid payment event payload: {}", ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.error("[Kafka] Failed to process payment event", ex);
            throw new IllegalStateException("Failed to process payment event", ex);
        }
    }

    @KafkaListener(topics = "searchjob.subscription.events", groupId = "notification-consumer-group")
    public void handleSubscriptionEvents(String message) {
        try {
            JsonNode root = objectMapper.readTree(message);
            String eventType = text(root, "event_type", text(root, "eventType"));
            JsonNode payload = root.has("payload") ? root.get("payload") : root;
            if ("subscription.activated".equalsIgnoreCase(eventType)) {
                String userId = text(payload, "user_id", text(payload, "userId"));
                if (userId.isBlank()) {
                    throw new IllegalArgumentException("subscription.activated event is missing user_id");
                }
                String userEmail = text(payload, "user_email", text(payload, "userEmail"));
                String planName = text(payload, "plan_name", text(payload, "planName", "gói dịch vụ"));
                String planCode = text(payload, "plan_code", text(payload, "planCode"));
                String subscriptionId = text(payload, "subscription_id", text(payload, "subscriptionId"));
                String orderId = text(payload, "order_id", text(payload, "orderId"));
                long amount = number(payload, "amount");
                String currency = text(payload, "currency", "VND");
                Map<String, Object> metadata = new HashMap<>();
                metadata.put("subscriptionId", subscriptionId);
                metadata.put("orderId", orderId);
                metadata.put("planCode", planCode);
                metadata.put("amount", amount);
                metadata.put("currency", currency);
                metadata.put("invoiceType", "SUBSCRIPTION_ACTIVATION");
                putEventIdIfPresent(metadata, text(root, "event_id", text(root, "eventId")));
                notificationService.create(new CreateNotificationRequest(
                        userId,
                        userEmail,
                        NotificationType.SUBSCRIPTION_ACTIVATED.getCode(),
                        userEmail.isBlank() ? NotificationChannel.IN_APP.getCode()
                                : NotificationChannel.IN_APP_AND_EMAIL.getCode(),
                        "Đăng ký gói dịch vụ thành công",
                        String.format("Gói dịch vụ %s đã được kích hoạt thành công. Hóa đơn: đơn hàng #%s - %,d %s.",
                                planName, orderId, amount, currency),
                        "/subscription",
                        metadata
                ));
                return;
            }
            if (!"subscription.expired".equalsIgnoreCase(eventType)) return;

            String userId = text(payload, "user_id", text(payload, "userId"));
            if (userId.isBlank()) throw new IllegalArgumentException("subscription.expired event is missing user_id");
            String planName = text(payload, "plan_name", text(payload, "planName", "gói dịch vụ"));
            String subscriptionId = text(payload, "subscription_id", text(payload, "subscriptionId"));
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("subscriptionId", subscriptionId);
            putEventIdIfPresent(metadata, text(root, "event_id", text(root, "eventId")));
            notificationService.create(new CreateNotificationRequest(
                    userId, null, NotificationType.SUBSCRIPTION_EXPIRED.getCode(), NotificationChannel.IN_APP.getCode(),
                    "Gói dịch vụ đã hết hạn", "Gói " + planName + " của bạn đã hết hạn.", "/subscription", metadata));
        } catch (IllegalArgumentException ex) {
            log.error("[Kafka] Malformed or invalid subscription event payload: {}", ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.error("[Kafka] Failed to process subscription event", ex);
            throw new IllegalStateException("Failed to process subscription event", ex);
        }
    }

    @KafkaListener(topics = "searchjob.company.events", groupId = "notification-consumer-group")
    public void handleCompanyEvents(String message) {
        try {
            JsonNode root = objectMapper.readTree(message);
            String eventType = text(root, "event_type", text(root, "eventType"));
            if (!"company.verification_updated".equalsIgnoreCase(eventType)) return;
            JsonNode payload = root.has("payload") ? root.get("payload") : root;
            String userId = text(payload, "user_id", text(payload, "userId"));
            if (userId.isBlank()) throw new IllegalArgumentException("company verification event is missing user_id");
            String companyName = text(payload, "company_name", text(payload, "companyName", "Doanh nghiệp"));
            String status = text(payload, "verification_status", text(payload, "verificationStatus"));
            String statusText = "VERIFIED".equalsIgnoreCase(status) ? "đã được xác minh" : "chưa được xác minh";
            String recipientEmail = text(payload, "contact_email", text(payload, "contactEmail"));
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("companyId", text(payload, "company_id", text(payload, "companyId")));
            metadata.put("verificationStatus", status);
            putEventIdIfPresent(metadata, text(root, "event_id", text(root, "eventId")));
            notificationService.create(new CreateNotificationRequest(
                    userId, recipientEmail, NotificationType.COMPANY_VERIFICATION.getCode(),
                    recipientEmail.isBlank() ? NotificationChannel.IN_APP.getCode() : NotificationChannel.IN_APP_AND_EMAIL.getCode(),
                    "Cập nhật xác minh doanh nghiệp",
                    "Hồ sơ " + companyName + " " + statusText + ".",
                    "/recruiter/company", metadata));
        } catch (IllegalArgumentException ex) {
            log.error("[Kafka] Malformed or invalid company event payload: {}", ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.error("[Kafka] Failed to process company event", ex);
            throw new IllegalStateException("Failed to process company event", ex);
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
                Map<String, Object> metadata = new HashMap<>();
                String eventId = text(root, "event_id", text(root, "eventId"));
                if (!eventId.isBlank()) metadata.put("eventId", eventId);
                notificationService.create(new CreateNotificationRequest(
                        recipientId,
                        recipientEmail,
                        type,
                        channel,
                        subject,
                        body,
                        actionUrl,
                        metadata.isEmpty() ? null : metadata
                ));
            }
        } catch (IllegalArgumentException ex) {
            log.error("[Kafka] Malformed or invalid notification command: {}", ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.error("[Kafka] Failed to process notification command", ex);
            throw new IllegalStateException("Failed to process notification command", ex);
        }
    }

    private void putEventIdIfPresent(Map<String, Object> metadata, String eventId) {
        if (eventId != null && !eventId.isBlank()) {
            metadata.put("eventId", eventId.trim());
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

    private long number(JsonNode node, String fieldName) {
        JsonNode value = node == null ? null : node.get(fieldName);
        if (value == null || value.isNull()) return 0;
        try {
            return value.isNumber() ? value.decimalValue().longValue() : Long.parseLong(value.asText());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private String applicationStatusBody(String jobTitle, String status, JsonNode note) {
        String body = "Hồ sơ ứng tuyển vị trí " + jobTitle
                + " của bạn đã được cập nhật trạng thái: " + translateStatus(status) + ".";
        String message = note.isTextual() ? note.textValue().strip() : "";
        // The audit log also uses note for direct offers and automated interview transitions.
        if (message.isEmpty() || message.startsWith("[DIRECT_HIRE_CONFIRMED]")
                || message.equals("Interview invitation sent")) {
            return body;
        }
        return body + "\n\nLời nhắn từ nhà tuyển dụng:\n" + message;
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

