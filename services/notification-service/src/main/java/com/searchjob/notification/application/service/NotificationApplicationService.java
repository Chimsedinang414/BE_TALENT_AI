package com.searchjob.notification.application.service;

import com.searchjob.notification.domain.port.in.EmailDeliveryUseCase;
import com.searchjob.notification.domain.port.in.NotificationUseCase;
import com.searchjob.notification.domain.port.out.NotificationRepositoryPort;
import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.dto.NotificationListResponse;
import com.searchjob.notification.dto.NotificationResponse;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.NotificationChannel;
import com.searchjob.notification.entity.NotificationType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure application service for notification lifecycle and queries.
 * No Spring annotations — wired by composition root.
 */
public class NotificationApplicationService implements NotificationUseCase {

    private static final Logger log = LoggerFactory.getLogger(NotificationApplicationService.class);

    private final NotificationRepositoryPort repository;
    private final EmailDeliveryUseCase emailDeliveryUseCase;

    public NotificationApplicationService(
            NotificationRepositoryPort repository,
            EmailDeliveryUseCase emailDeliveryUseCase) {
        this.repository = repository;
        this.emailDeliveryUseCase = emailDeliveryUseCase;
    }

    @Override
    public NotificationListResponse getNotifications(String recipientId, Boolean unreadOnly, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<Notification> pageResult;

        if (Boolean.TRUE.equals(unreadOnly)) {
            pageResult = repository.findAllByRecipientIdAndReadFalse(recipientId, pageable);
        } else {
            pageResult = repository.findAllByRecipientId(recipientId, pageable);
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

    @Override
    public long getUnreadCount(String recipientId) {
        return repository.countByRecipientIdAndReadFalse(recipientId);
    }

    @Override
    public NotificationResponse markAsRead(String recipientId, String id) {
        Notification notification = repository.findByIdAndRecipientId(id, recipientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Thông báo không tồn tại hoặc không thuộc quyền sở hữu"));

        if (!notification.read) {
            notification.read = true;
            notification.readAt = Instant.now();
            notification = repository.save(notification);
        }

        return NotificationResponse.from(notification);
    }

    @Override
    public long markAllAsRead(String recipientId) {
        List<Notification> unreadList = repository.findAllUnread(recipientId);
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

    @Override
    public Notification create(CreateNotificationRequest request) {
        String eventKey = resolveEventKey(request);
        NotificationChannel targetChannel = NotificationChannel.fromCode(request.channel());

        Notification notification = new Notification();
        notification.id = eventKey == null
                ? UUID.randomUUID().toString()
                : UUID.nameUUIDFromBytes(("inapp:" + eventKey + ":" + request.recipientId()).getBytes(StandardCharsets.UTF_8)).toString();
        notification.recipientId = request.recipientId();
        notification.recipientEmail = request.recipientEmail();
        notification.type = NotificationType.fromCode(request.type()).getCode();
        notification.channel = targetChannel.getCode();
        notification.subject = request.subject();
        notification.body = request.body();
        notification.actionUrl = request.actionUrl();
        notification.metadata = request.metadata();
        notification.read = false;
        notification.status = "sent";
        notification.sentAt = Instant.now();
        notification.createdAt = Instant.now();

        Notification saved;
        boolean newlyCreated = false;
        if (eventKey != null) {
            try {
                saved = repository.insert(notification);
                newlyCreated = true;
            } catch (DuplicateKeyException ex) {
                saved = repository.findByIdAndRecipientId(notification.id, request.recipientId()).orElse(notification);
                log.info("[Notification] Duplicate in-app notification skipped idempotently: id={}, recipient={}",
                        saved.id, saved.recipientId);
            }
        } else {
            saved = repository.insert(notification);
            newlyCreated = true;
        }

        if (newlyCreated) {
            log.info("[Notification] Created in-app notification: id={}, recipient={}, type={}",
                    saved.id, saved.recipientId, saved.type);
        }

        if (requiresEmail(targetChannel) && emailDeliveryUseCase != null) {
            emailDeliveryUseCase.enqueueAndDispatch(saved, eventKey != null ? eventKey : saved.id);
        }

        return saved;
    }

    private static boolean requiresEmail(NotificationChannel channel) {
        return channel == NotificationChannel.EMAIL || channel == NotificationChannel.IN_APP_AND_EMAIL;
    }

    private static String resolveEventKey(CreateNotificationRequest request) {
        Map<String, Object> metadata = request.metadata();
        if (metadata != null) {
            Object eventId = metadata.get("eventId");
            if (eventId != null && !eventId.toString().isBlank()) {
                return eventId.toString().trim();
            }
            Object orderId = metadata.get("orderId");
            if (orderId != null && !orderId.toString().isBlank()) {
                return request.type() + ":order:" + orderId.toString().trim();
            }
            Object applicationId = metadata.get("applicationId");
            if (applicationId != null && !applicationId.toString().isBlank()) {
                return request.type() + ":app:" + applicationId.toString().trim();
            }
        }
        return null;
    }
}
