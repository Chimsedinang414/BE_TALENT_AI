package com.searchjob.notification.service;

import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.dto.NotificationListResponse;
import com.searchjob.notification.dto.NotificationResponse;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.NotificationChannel;
import com.searchjob.notification.entity.NotificationType;
import com.searchjob.notification.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository repository;
    private final EmailService emailService;
    private final com.searchjob.notification.channel.NotificationChannelDispatcher channelDispatcher;

    @Autowired
    public NotificationService(
            NotificationRepository repository,
            EmailService emailService,
            @Autowired(required = false) com.searchjob.notification.channel.NotificationChannelDispatcher channelDispatcher) {
        this.repository = repository;
        this.emailService = emailService;
        this.channelDispatcher = channelDispatcher != null
                ? channelDispatcher
                : new com.searchjob.notification.channel.NotificationChannelDispatcher(
                        List.of(new com.searchjob.notification.channel.EmailChannelSender(emailService))
                );
    }

    public NotificationService(NotificationRepository repository, EmailService emailService) {
        this(repository, emailService, null);
    }

    public NotificationListResponse getNotifications(String recipientId, Boolean unreadOnly, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<Notification> pageResult;

        if (Boolean.TRUE.equals(unreadOnly)) {
            pageResult = repository.findAllByRecipientIdAndReadOrderByCreatedAtDesc(recipientId, false, pageable);
        } else {
            pageResult = repository.findAllByRecipientIdOrderByCreatedAtDesc(recipientId, pageable);
        }

        long unreadCount = repository.countByRecipientIdAndReadFalse(recipientId);
        List<NotificationResponse> items = pageResult.getContent().stream()
                .map(NotificationResponse::from)
                .toList();

        return new NotificationListResponse(
                items,
                pageResult.getTotalElements(),
                pageResult.getTotalPages(),
                pageResult.getNumber(),
                unreadCount
        );
    }

    public long getUnreadCount(String recipientId) {
        return repository.countByRecipientIdAndReadFalse(recipientId);
    }

    public NotificationResponse markAsRead(String recipientId, String id) {
        Notification notification = repository.findByIdAndRecipientId(id, recipientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Thông báo không tồn tại hoặc không thuộc quyền sở hữu"));

        if (!notification.read) {
            notification.read = true;
            notification.readAt = Instant.now();
            notification = repository.save(notification);
        }

        return NotificationResponse.from(notification);
    }

    public long markAllAsRead(String recipientId) {
        List<Notification> unreadList = repository.findAllByRecipientIdAndReadFalse(recipientId);
        if (unreadList.isEmpty()) {
            return 0;
        }

        Instant now = Instant.now();
        for (Notification n : unreadList) {
            n.read = true;
            n.readAt = now;
        }
        repository.saveAll(unreadList);
        return unreadList.size();
    }

    public Notification create(CreateNotificationRequest request) {
        Notification notification = new Notification();
        Object eventIdValue = request.metadata() == null ? null : request.metadata().get("eventId");
        String eventId = eventIdValue == null ? null : eventIdValue.toString().trim();
        notification.id = eventId == null || eventId.isBlank()
                ? UUID.randomUUID().toString()
                : UUID.nameUUIDFromBytes((eventId + ":" + request.recipientId()).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        notification.recipientId = request.recipientId();
        notification.recipientEmail = request.recipientEmail();
        notification.type = NotificationType.fromCode(request.type()).getCode();
        notification.channel = NotificationChannel.fromCode(request.channel()).getCode();
        notification.subject = request.subject();
        notification.body = request.body();
        notification.actionUrl = request.actionUrl();
        notification.metadata = request.metadata();
        notification.read = false;
        notification.status = "sent";
        notification.sentAt = Instant.now();
        notification.createdAt = Instant.now();

        if (eventId != null && !eventId.isBlank()) {
            var existing = repository.findByIdAndRecipientId(notification.id, request.recipientId());
            if (existing.isPresent()) return existing.get();
        }

        Notification saved = repository.save(notification);
        log.info("[Notification] Created in-app notification: id={}, recipient={}, type={}",
                saved.id, saved.recipientId, saved.type);

        // Kích hoạt phân phối thông báo qua đa kênh theo Strategy Pattern (In-App, Email...)
        channelDispatcher.dispatch(saved);

        return saved;
    }

    private String buildEmailTemplate(String subject, String body, String actionUrl) {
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

    private String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}

