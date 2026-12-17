package com.searchjob.notification.application.service;

import com.searchjob.notification.domain.port.in.EmailDeliveryUseCase;
import com.searchjob.notification.domain.port.in.NotificationUseCase;
import com.searchjob.notification.domain.port.out.NotificationRepositoryPort;
import com.searchjob.notification.domain.port.out.NotificationCreatedPublisher;
import com.searchjob.notification.domain.port.out.PushNotificationUseCase;
import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.dto.NotificationListResponse;
import com.searchjob.notification.dto.NotificationResponse;
import com.searchjob.notification.dto.NotificationPreferencesResponse;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.NotificationChannel;
import com.searchjob.notification.entity.NotificationType;
import com.searchjob.notification.entity.NotificationPreferences;
import com.searchjob.notification.repository.NotificationPreferencesRepository;
import com.searchjob.notification.service.UnreadCountCache;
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
    private final NotificationPreferencesRepository preferencesRepository;
    private final NotificationCreatedPublisher createdPublisher;
    private final UnreadCountCache unreadCountCache;
    private final PushNotificationUseCase pushNotifications;

    public NotificationApplicationService(
            NotificationRepositoryPort repository,
            EmailDeliveryUseCase emailDeliveryUseCase) {
        this(repository, emailDeliveryUseCase, null, null, null, null);
    }

    public NotificationApplicationService(
            NotificationRepositoryPort repository,
            EmailDeliveryUseCase emailDeliveryUseCase,
            NotificationPreferencesRepository preferencesRepository,
            NotificationCreatedPublisher createdPublisher,
            UnreadCountCache unreadCountCache,
            PushNotificationUseCase pushNotifications) {
        this.repository = repository;
        this.emailDeliveryUseCase = emailDeliveryUseCase;
        this.preferencesRepository = preferencesRepository;
        this.createdPublisher = createdPublisher;
        this.unreadCountCache = unreadCountCache;
        this.pushNotifications = pushNotifications;
    }

    @Override
    public NotificationListResponse getNotifications(String recipientId, Boolean unreadOnly, int page, int size) {
        return getNotifications(recipientId, unreadOnly, page, size, null);
    }

    @Override
    public NotificationListResponse getNotifications(String recipientId, Boolean unreadOnly, int page, int size,
                                                     String afterId) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<Notification> pageResult;

        if (afterId != null && !afterId.isBlank()) {
            Notification cursor = repository.findByIdAndRecipientId(afterId, recipientId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Mốc thông báo không tồn tại hoặc không thuộc quyền sở hữu"));
            pageResult = repository.findAfterId(recipientId, unreadOnly, cursor.createdAt, cursor.id, pageable);
        } else if (Boolean.TRUE.equals(unreadOnly)) {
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
        if (unreadCountCache != null) {
            Long cached = unreadCountCache.get(recipientId);
            if (cached != null) return cached;
        }
        long count = repository.countByRecipientIdAndReadFalse(recipientId);
        if (unreadCountCache != null) unreadCountCache.put(recipientId, count);
        return count;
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
            if (unreadCountCache != null) unreadCountCache.invalidate(recipientId);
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
        if (unreadCountCache != null) unreadCountCache.invalidate(recipientId);
        return unreadList.size();
    }

    @Override
    public NotificationPreferencesResponse getPreferences(String recipientId) {
        return new NotificationPreferencesResponse(preferencesFor(recipientId));
    }

    @Override
    public NotificationPreferencesResponse updatePreferences(
            String recipientId, Map<String, NotificationPreferences.Channels> requested) {
        if (preferencesRepository == null) throw new IllegalStateException("Notification preferences are not configured");
        Map<String, NotificationPreferences.Channels> normalized = new java.util.LinkedHashMap<>();
        if (requested != null) {
            requested.forEach((type, channels) -> {
                NotificationType notificationType = java.util.Arrays.stream(NotificationType.values())
                        .filter(candidate -> candidate.getCode().equalsIgnoreCase(type)
                                || candidate.name().equalsIgnoreCase(type))
                        .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "Unknown notification type: " + type));
                if (channels == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Channel preferences are required for " + type);
                normalized.put(notificationType.getCode(), channels);
            });
        }
        preferencesRepository.save(preferenceDocument(recipientId, normalized));
        return new NotificationPreferencesResponse(preferencesFor(recipientId));
    }

    @Override
    public void disableEmailNotifications(String recipientId) {
        Map<String, NotificationPreferences.Channels> updated = new java.util.LinkedHashMap<>(preferencesFor(recipientId));
        updated.replaceAll((type, channels) -> new NotificationPreferences.Channels(
                channels.inApp(), false, channels.push()));
        updatePreferences(recipientId, updated);
    }

    @Override
    public Notification create(CreateNotificationRequest request) {
        String eventKey = resolveEventKey(request);
        NotificationChannel targetChannel = NotificationChannel.fromCode(request.channel());
        NotificationPreferences.Channels channelPreferences = channelPreferences(request.recipientId(), request.type());
        boolean wantsInApp = targetChannel != NotificationChannel.EMAIL && channelPreferences.inApp();
        boolean wantsEmail = requiresEmail(targetChannel) && channelPreferences.email();

        Notification notification = new Notification();
        notification.type = NotificationType.fromCode(request.type()).getCode();
        notification.id = eventKey == null
                ? UUID.randomUUID().toString()
                : UUID.nameUUIDFromBytes(("inapp:" + eventKey + ":" + request.recipientId() + ":" + notification.type)
                    .getBytes(StandardCharsets.UTF_8)).toString();
        notification.recipientId = request.recipientId();
        notification.recipientEmail = request.recipientEmail();
        notification.channel = targetChannel.getCode();
        notification.subject = request.subject();
        notification.body = request.body();
        notification.actionUrl = request.actionUrl();
        notification.metadata = request.metadata();
        notification.read = false;
        notification.status = "sent";
        notification.sentAt = Instant.now();
        notification.createdAt = Instant.now();

        Notification saved = notification;
        boolean newlyCreated = false;
        if (wantsInApp) {
            saved.channel = wantsEmail ? NotificationChannel.IN_APP_AND_EMAIL.getCode() : NotificationChannel.IN_APP.getCode();
            if (eventKey != null) {
                try {
                    saved = repository.insert(notification);
                    newlyCreated = true;
                } catch (DuplicateKeyException ex) {
                    saved = repository.findByIdAndRecipientId(notification.id, request.recipientId()).orElse(notification);
                    log.info("[Notification] Duplicate in-app notification skipped id={}, recipient={}",
                            saved.id, saved.recipientId);
                }
            } else {
                saved = repository.insert(notification);
                newlyCreated = true;
            }
            if (newlyCreated) {
                log.info("[Notification] Created in-app notification: id={}, recipient={}, type={}",
                        saved.id, saved.recipientId, saved.type);
                if (createdPublisher != null) {
                    if (unreadCountCache != null) unreadCountCache.invalidate(saved.recipientId);
                    createdPublisher.publish(saved.recipientId, NotificationResponse.from(saved),
                            getUnreadCount(saved.recipientId));
                }
            }
        }

        if (wantsEmail && emailDeliveryUseCase != null) {
            emailDeliveryUseCase.enqueueAndDispatch(saved,
                    eventKey != null ? eventKey + ":" + saved.type : saved.id);
        }
        if (channelPreferences.push() && pushNotifications != null && targetChannel != NotificationChannel.EMAIL
                && !NotificationType.AUTH_OTP_REQUESTED.getCode().equals(saved.type)) {
            try {
                pushNotifications.enqueue(saved,
                        eventKey != null ? eventKey + ":" + saved.type : saved.id);
            } catch (RuntimeException ex) {
                log.warn("[Push] Could not enqueue notification {} error={}", saved.id, ex.getClass().getSimpleName());
            }
        }

        return saved;
    }

    private static boolean requiresEmail(NotificationChannel channel) {
        return channel == NotificationChannel.EMAIL || channel == NotificationChannel.IN_APP_AND_EMAIL;
    }

    private NotificationPreferences.Channels channelPreferences(String recipientId, String type) {
        if (preferencesRepository == null) return NotificationPreferences.Channels.enabledByDefault();
        String normalizedType = NotificationType.fromCode(type).getCode();
        NotificationPreferences document = preferencesRepository.findById(recipientId).orElse(null);
        if (document == null || document.preferences == null) return NotificationPreferences.Channels.enabledByDefault();
        return document.preferences.getOrDefault(normalizedType, NotificationPreferences.Channels.enabledByDefault());
    }

    private Map<String, NotificationPreferences.Channels> preferencesFor(String recipientId) {
        Map<String, NotificationPreferences.Channels> result = new java.util.LinkedHashMap<>();
        for (NotificationType type : NotificationType.values()) result.put(type.getCode(), NotificationPreferences.Channels.enabledByDefault());
        if (preferencesRepository != null) {
            preferencesRepository.findById(recipientId).map(document -> document.preferences).orElse(Map.of())
                    .forEach((type, channels) -> { if (channels != null) result.put(type, channels); });
        }
        return result;
    }

    private NotificationPreferences preferenceDocument(String recipientId,
            Map<String, NotificationPreferences.Channels> preferences) {
        NotificationPreferences document = new NotificationPreferences();
        document.recipientId = recipientId;
        document.preferences = preferences;
        return document;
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
                return NotificationType.fromCode(request.type()).getCode() + ":order:" + orderId.toString().trim();
            }
            Object applicationId = metadata.get("applicationId");
            if (applicationId != null && !applicationId.toString().isBlank()) {
                Object status = metadata.get("applicationStatus");
                return NotificationType.fromCode(request.type()).getCode() + ":app:" + applicationId.toString().trim()
                        + (status == null ? "" : ":" + status.toString().trim());
            }
            Object subscriptionId = metadata.get("subscriptionId");
            if (subscriptionId != null && !subscriptionId.toString().isBlank()) {
                return NotificationType.fromCode(request.type()).getCode() + ":subscription:" + subscriptionId.toString().trim();
            }
            Object companyId = metadata.get("companyId");
            if (companyId != null && !companyId.toString().isBlank()) {
                Object status = metadata.get("verificationStatus");
                return NotificationType.fromCode(request.type()).getCode() + ":company:" + companyId.toString().trim()
                        + (status == null ? "" : ":" + status.toString().trim());
            }
        }
        return null;
    }
}
