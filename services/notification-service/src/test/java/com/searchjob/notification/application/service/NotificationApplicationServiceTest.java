package com.searchjob.notification.application.service;

import com.searchjob.notification.domain.port.in.EmailDeliveryUseCase;
import com.searchjob.notification.domain.port.out.NotificationRepositoryPort;
import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.dto.NotificationListResponse;
import com.searchjob.notification.dto.NotificationResponse;
import com.searchjob.notification.entity.EmailDelivery;
import com.searchjob.notification.entity.Notification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationApplicationServiceTest {

    private FakeNotificationRepositoryPort repository;
    private FakeEmailDeliveryUseCase emailDeliveryUseCase;
    private NotificationApplicationService service;

    @BeforeEach
    void setUp() {
        repository = new FakeNotificationRepositoryPort();
        emailDeliveryUseCase = new FakeEmailDeliveryUseCase();
        service = new NotificationApplicationService(repository, emailDeliveryUseCase);
    }

    @Test
    @DisplayName("Should create in-app notification successfully")
    void should_create_in_app_notification() {
        CreateNotificationRequest request = new CreateNotificationRequest(
                "user-1",
                "candidate@test.com",
                "application_submitted",
                "in_app",
                "Nộp hồ sơ thành công",
                "Bạn đã nộp đơn vào vị trí Java Developer",
                "/applications/123",
                Map.of("appId", "123")
        );

        Notification notification = service.create(request);

        assertThat(notification.id).isNotNull();
        assertThat(notification.recipientId).isEqualTo("user-1");
        assertThat(notification.type).isEqualTo("application_submitted");
        assertThat(emailDeliveryUseCase.dispatchedDeliveries).isEmpty();
    }

    @Test
    @DisplayName("Should trigger email dispatch when channel is in_app_and_email")
    void should_trigger_email_dispatch() {
        CreateNotificationRequest request = new CreateNotificationRequest(
                "user-1",
                "candidate@test.com",
                "application_submitted",
                "in_app_and_email",
                "Nộp hồ sơ thành công",
                "Bạn đã nộp đơn vào vị trí Java Developer",
                "/applications/123",
                null
        );

        Notification notification = service.create(request);

        assertThat(notification.id).isNotNull();
        assertThat(emailDeliveryUseCase.dispatchedDeliveries).hasSize(1);
        assertThat(emailDeliveryUseCase.dispatchedDeliveries.get(0).recipientEmail).isEqualTo("candidate@test.com");
    }

    @Test
    @DisplayName("Should get paginated notifications list and unread count")
    void should_get_notifications_list() {
        Notification n1 = createNotification("user-1", false);
        Notification n2 = createNotification("user-1", true);
        repository.storage.put(n1.id, n1);
        repository.storage.put(n2.id, n2);

        NotificationListResponse response = service.getNotifications("user-1", false, 0, 10);

        assertThat(response.items()).hasSize(2);
        assertThat(response.unreadCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should mark notification as read")
    void should_mark_as_read() {
        Notification n = createNotification("user-1", false);
        repository.storage.put(n.id, n);

        NotificationResponse response = service.markAsRead("user-1", n.id);

        assertThat(response.read()).isTrue();
        assertThat(response.readAt()).isNotNull();
    }

    @Test
    @DisplayName("Should mark all unread notifications as read")
    void should_mark_all_as_read() {
        Notification n1 = createNotification("user-1", false);
        Notification n2 = createNotification("user-1", false);
        repository.storage.put(n1.id, n1);
        repository.storage.put(n2.id, n2);

        long marked = service.markAllAsRead("user-1");

        assertThat(marked).isEqualTo(2);
        assertThat(service.getUnreadCount("user-1")).isEqualTo(0);
    }

    private Notification createNotification(String recipientId, boolean isRead) {
        Notification n = new Notification();
        n.id = UUID.randomUUID().toString();
        n.recipientId = recipientId;
        n.type = "system";
        n.channel = "in_app";
        n.subject = "Subject";
        n.body = "Body";
        n.read = isRead;
        n.createdAt = java.time.Instant.now();
        return n;
    }

    static class FakeNotificationRepositoryPort implements NotificationRepositoryPort {
        Map<String, Notification> storage = new LinkedHashMap<>();

        @Override public Notification insert(Notification notification) {
            storage.put(notification.id, notification);
            return notification;
        }
        @Override public Notification save(Notification notification) {
            storage.put(notification.id, notification);
            return notification;
        }
        @Override public Optional<Notification> findByIdAndRecipientId(String id, String recipientId) {
            Notification n = storage.get(id);
            return (n != null && recipientId.equals(n.recipientId)) ? Optional.of(n) : Optional.empty();
        }
        @Override public Page<Notification> findAllByRecipientId(String recipientId, Pageable pageable) {
            List<Notification> list = storage.values().stream().filter(n -> recipientId.equals(n.recipientId)).toList();
            return new PageImpl<>(list, pageable, list.size());
        }
        @Override public Page<Notification> findAllByRecipientIdAndReadFalse(String recipientId, Pageable pageable) {
            List<Notification> list = storage.values().stream().filter(n -> recipientId.equals(n.recipientId) && !n.read).toList();
            return new PageImpl<>(list, pageable, list.size());
        }
        @Override public List<Notification> findAllUnread(String recipientId) {
            return storage.values().stream().filter(n -> recipientId.equals(n.recipientId) && !n.read).toList();
        }
        @Override public List<Notification> saveAll(List<Notification> notifications) {
            notifications.forEach(n -> storage.put(n.id, n));
            return notifications;
        }
        @Override public long countByRecipientIdAndReadFalse(String recipientId) {
            return storage.values().stream().filter(n -> recipientId.equals(n.recipientId) && !n.read).count();
        }
    }

    static class FakeEmailDeliveryUseCase implements EmailDeliveryUseCase {
        List<Notification> dispatchedDeliveries = new ArrayList<>();
        @Override public EmailDelivery enqueueAndDispatch(Notification notification, String eventKey) {
            dispatchedDeliveries.add(notification);
            EmailDelivery delivery = new EmailDelivery();
            delivery.id = UUID.randomUUID().toString();
            delivery.recipientEmail = notification.recipientEmail;
            return delivery;
        }
        @Override public void processDelivery(String deliveryId) {}
        @Override public int retryPendingDeliveries() { return 0; }
    }
}
