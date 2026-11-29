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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Legacy notification service retained only for historical unit tests.
 * Active runtime uses {@link com.searchjob.notification.application.service.NotificationApplicationService}.
 */
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository repository;
    private final EmailService emailService;
    private final com.searchjob.notification.channel.NotificationChannelDispatcher channelDispatcher;
    private final EmailDeliveryService emailDeliveryService;

    @Autowired
    public NotificationService(
            NotificationRepository repository,
            EmailService emailService,
            @Autowired(required = false) com.searchjob.notification.channel.NotificationChannelDispatcher channelDispatcher,
            @Autowired(required = false) EmailDeliveryService emailDeliveryService) {
        this.repository = repository;
        this.emailService = emailService;
        this.channelDispatcher = channelDispatcher != null
                ? channelDispatcher
                : new com.searchjob.notification.channel.NotificationChannelDispatcher(
                        List.of(new com.searchjob.notification.channel.EmailChannelSender(emailService))
                );
        this.emailDeliveryService = emailDeliveryService;
    }

    public NotificationService(
            NotificationRepository repository,
            EmailService emailService,
            com.searchjob.notification.channel.NotificationChannelDispatcher channelDispatcher) {
        this(repository, emailService, channelDispatcher, null);
    }

    public NotificationService(NotificationRepository repository, EmailService emailService) {
        this(repository, emailService, null, null);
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

    /**
     * Step 1: Atomically persist the in-app notification with a deterministic idempotency key.
     * Step 2: Enqueue email delivery under its own separate idempotency key and retry asynchronously
     * so SMTP errors never block Kafka consumer offsets or create duplicate emails on replay.
     */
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

        // Step 2: Email delivery has its own independent idempotency key & retry lifecycle,
        // so we can safely attempt/ensure enqueueing even when Step 1 already existed (crash recovery).
        if (requiresEmail(targetChannel)) {
            if (emailDeliveryService != null) {
                emailDeliveryService.enqueueAndDispatch(saved, eventKey != null ? eventKey : saved.id);
            } else if (newlyCreated) {
                channelDispatcher.dispatch(saved);
            }
        } else if (newlyCreated) {
            channelDispatcher.dispatch(saved);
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
