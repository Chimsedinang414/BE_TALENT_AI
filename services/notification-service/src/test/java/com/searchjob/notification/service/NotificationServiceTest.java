package com.searchjob.notification.service;

import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.dto.NotificationListResponse;
import com.searchjob.notification.dto.NotificationResponse;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationServiceTest {

    private FakeNotificationRepository repository;
    private FakeEmailService emailService;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        repository = new FakeNotificationRepository();
        emailService = new FakeEmailService();
        service = new NotificationService(repository, emailService);
    }

    @Test
    @DisplayName("Should create in-app notification successfully")
    void should_create_in_app_notification_successfully() {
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

        Notification result = service.create(request);

        assertThat(result.id).isNotNull();
        assertThat(result.recipientId).isEqualTo("user-1");
        assertThat(result.type).isEqualTo("application_submitted");
        assertThat(result.subject).isEqualTo("Nộp hồ sơ thành công");
        assertThat(result.read).isFalse();
        assertThat(emailService.sentCount).isEqualTo(0);
    }

    @Test
    @DisplayName("Should trigger email when channel is in_app_and_email")
    void should_trigger_email_when_channel_is_in_app_and_email() {
        CreateNotificationRequest request = new CreateNotificationRequest(
                "user-1",
                "candidate@test.com",
                "application_submitted",
                "in_app_and_email",
                "Nộp hồ sơ thành công",
                "Bạn đã nộp đơn thành công",
                "/applications/123",
                null
        );

        Notification result = service.create(request);

        assertThat(result.id).isNotNull();
        assertThat(emailService.sentCount).isEqualTo(1);
        assertThat(emailService.lastToEmail).isEqualTo("candidate@test.com");
        assertThat(emailService.lastSubject).isEqualTo("Nộp hồ sơ thành công");
    }

    @Test
    @DisplayName("Should get notifications list with unread count")
    void should_get_notifications_list_with_unread_count() {
        createNotification("user-1", "Notice 1", false);
        createNotification("user-1", "Notice 2", true);
        createNotification("user-2", "Notice for user 2", false);

        NotificationListResponse response = service.getNotifications("user-1", false, 0, 10);

        assertThat(response.items()).hasSize(2);
        assertThat(response.unreadCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should filter unread notifications when unreadOnly is true")
    void should_filter_unread_notifications() {
        createNotification("user-1", "Notice 1", false);
        createNotification("user-1", "Notice 2", true);

        NotificationListResponse response = service.getNotifications("user-1", true, 0, 10);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).read()).isFalse();
    }

    @Test
    @DisplayName("Should mark single notification as read")
    void should_mark_single_notification_as_read() {
        Notification n = createNotification("user-1", "Notice 1", false);

        NotificationResponse updated = service.markAsRead("user-1", n.id);

        assertThat(updated.read()).isTrue();
        assertThat(updated.readAt()).isNotNull();
        assertThat(service.getUnreadCount("user-1")).isEqualTo(0);
    }

    @Test
    @DisplayName("Should throw 404 when marking notification of another user")
    void should_throw_404_when_marking_notification_of_another_user() {
        Notification n = createNotification("user-1", "Notice 1", false);

        assertThatThrownBy(() -> service.markAsRead("user-2", n.id))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode().value()).isEqualTo(404));
    }

    @Test
    @DisplayName("Should mark all notifications as read")
    void should_mark_all_notifications_as_read() {
        createNotification("user-1", "Notice 1", false);
        createNotification("user-1", "Notice 2", false);
        createNotification("user-1", "Notice 3", true);

        long markedCount = service.markAllAsRead("user-1");

        assertThat(markedCount).isEqualTo(2);
        assertThat(service.getUnreadCount("user-1")).isEqualTo(0);
    }

    private Notification createNotification(String recipientId, String subject, boolean read) {
        Notification n = new Notification();
        n.id = UUID.randomUUID().toString();
        n.recipientId = recipientId;
        n.subject = subject;
        n.body = "Body of " + subject;
        n.type = "system";
        n.channel = "in_app";
        n.read = read;
        n.status = "sent";
        n.createdAt = Instant.now();
        if (read) n.readAt = Instant.now();
        return repository.save(n);
    }

    // ==========================================
    // Test Doubles (Fakes)
    // ==========================================

    private static class FakeEmailService extends EmailService {
        public int sentCount = 0;
        public String lastToEmail;
        public String lastSubject;

        public FakeEmailService() {
            super(null);
        }

        @Override
        public void sendEmail(String toEmail, String subject, String bodyHtml) {
            this.sentCount++;
            this.lastToEmail = toEmail;
            this.lastSubject = subject;
        }
    }

    private static class FakeNotificationRepository implements NotificationRepository {
        private final Map<String, Notification> storage = new HashMap<>();

        @Override
        public Page<Notification> findAllByRecipientIdOrderByCreatedAtDesc(String recipientId, Pageable pageable) {
            List<Notification> list = storage.values().stream()
                    .filter(n -> recipientId.equals(n.recipientId))
                    .sorted((a, b) -> b.createdAt.compareTo(a.createdAt))
                    .toList();
            return new PageImpl<>(list, pageable, list.size());
        }

        @Override
        public Page<Notification> findAllByRecipientIdAndReadOrderByCreatedAtDesc(String recipientId, boolean read, Pageable pageable) {
            List<Notification> list = storage.values().stream()
                    .filter(n -> recipientId.equals(n.recipientId) && n.read == read)
                    .sorted((a, b) -> b.createdAt.compareTo(a.createdAt))
                    .toList();
            return new PageImpl<>(list, pageable, list.size());
        }

        @Override
        public List<Notification> findAllByRecipientIdAndReadFalse(String recipientId) {
            return storage.values().stream()
                    .filter(n -> recipientId.equals(n.recipientId) && !n.read)
                    .toList();
        }

        @Override
        public long countByRecipientIdAndReadFalse(String recipientId) {
            return storage.values().stream()
                    .filter(n -> recipientId.equals(n.recipientId) && !n.read)
                    .count();
        }

        @Override
        public Optional<Notification> findByIdAndRecipientId(String id, String recipientId) {
            Notification n = storage.get(id);
            return (n != null && recipientId.equals(n.recipientId)) ? Optional.of(n) : Optional.empty();
        }

        @Override
        public void deleteAllByRecipientId(String recipientId) {
            storage.values().removeIf(n -> recipientId.equals(n.recipientId));
        }

        @Override
        @SuppressWarnings("unchecked")
        public <S extends Notification> S save(S entity) {
            if (entity.createdAt == null) entity.createdAt = Instant.now();
            storage.put(entity.id, entity);
            return entity;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <S extends Notification> List<S> saveAll(Iterable<S> entities) {
            List<S> result = new ArrayList<>();
            for (S e : entities) {
                result.add(save(e));
            }
            return result;
        }

        @Override public Optional<Notification> findById(String s) { return Optional.ofNullable(storage.get(s)); }
        @Override public boolean existsById(String s) { return storage.containsKey(s); }
        @Override public List<Notification> findAll() { return new ArrayList<>(storage.values()); }
        @Override public List<Notification> findAllById(Iterable<String> strings) { return List.of(); }
        @Override public long count() { return storage.size(); }
        @Override public void deleteById(String s) { storage.remove(s); }
        @Override public void delete(Notification entity) { storage.remove(entity.id); }
        @Override public void deleteAllById(Iterable<? extends String> strings) {}
        @Override public void deleteAll(Iterable<? extends Notification> entities) {}
        @Override public void deleteAll() { storage.clear(); }
        @Override public List<Notification> findAll(org.springframework.data.domain.Sort sort) { return List.of(); }
        @Override public Page<Notification> findAll(Pageable pageable) { return null; }
        @Override public <S extends Notification> S insert(S entity) { return save(entity); }
        @Override public <S extends Notification> List<S> insert(Iterable<S> entities) { return List.of(); }
        @Override public <S extends Notification> Optional<S> findOne(org.springframework.data.domain.Example<S> example) { return Optional.empty(); }
        @Override public <S extends Notification> List<S> findAll(org.springframework.data.domain.Example<S> example) { return List.of(); }
        @Override public <S extends Notification> List<S> findAll(org.springframework.data.domain.Example<S> example, org.springframework.data.domain.Sort sort) { return List.of(); }
        @Override public <S extends Notification> Page<S> findAll(org.springframework.data.domain.Example<S> example, Pageable pageable) { return null; }
        @Override public <S extends Notification> long count(org.springframework.data.domain.Example<S> example) { return 0; }
        @Override public <S extends Notification> boolean exists(org.springframework.data.domain.Example<S> example) { return false; }
        @Override public <S extends Notification, R> R findBy(org.springframework.data.domain.Example<S> example, java.util.function.Function<org.springframework.data.repository.query.FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
    }
}

