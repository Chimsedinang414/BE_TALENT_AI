package com.searchjob.notification.service;

import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.dto.NotificationListResponse;
import com.searchjob.notification.dto.NotificationResponse;
import com.searchjob.notification.entity.EmailDelivery;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.repository.EmailDeliveryRepository;
import com.searchjob.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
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
    private FakeEmailDeliveryRepository emailDeliveryRepository;
    private FakeEmailService emailService;
    private EmailDeliveryService emailDeliveryService;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        repository = new FakeNotificationRepository();
        emailDeliveryRepository = new FakeEmailDeliveryRepository();
        emailService = new FakeEmailService();
        emailDeliveryService = new EmailDeliveryService(emailDeliveryRepository, emailService);
        service = new NotificationService(repository, emailService, null, emailDeliveryService);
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

    @Test
    @DisplayName("Should prevent duplicate in-app notification and duplicate email when same event is replayed")
    void should_be_idempotent_for_in_app_and_email_when_same_event_replayed() {
        CreateNotificationRequest request = new CreateNotificationRequest(
                "user-1",
                "candidate@talentai.vn",
                "payment_success",
                "in_app_and_email",
                "Thanh toán thành công",
                "Gói PRO đã được kích hoạt",
                "/recruiter/subscription",
                Map.of("eventId", "evt-pay-001", "orderId", "ord-001")
        );

        Notification first = service.create(request);
        Notification second = service.create(request);

        assertThat(second.id).isEqualTo(first.id);
        assertThat(repository.count()).isEqualTo(1);
        assertThat(emailDeliveryRepository.count()).isEqualTo(1);
        assertThat(emailService.sentCount).isEqualTo(1);
    }

    @Test
    @DisplayName("Should persist pending email retry without throwing on SMTP failure and send on subsequent retry")
    void should_schedule_email_retry_when_smtp_fails_and_send_on_retry() {
        emailService.shouldThrow = true;

        CreateNotificationRequest request = new CreateNotificationRequest(
                "user-2",
                "recruiter@talentai.vn",
                "payment_success",
                "in_app_and_email",
                "Kích hoạt gói PRO",
                "Đơn hàng đã được thanh toán",
                "/recruiter/subscription",
                Map.of("orderId", "ord-retry-999")
        );

        // Step 1 succeeds and Step 2 records failure as PENDING without propagating exception to Kafka
        Notification saved = service.create(request);
        assertThat(saved.id).isNotNull();
        assertThat(repository.count()).isEqualTo(1);
        assertThat(emailDeliveryRepository.count()).isEqualTo(1);
        assertThat(emailService.sentCount).isEqualTo(0);

        EmailDelivery failedAttempt = emailDeliveryRepository.findAll().get(0);
        assertThat(failedAttempt.status).isEqualTo(EmailDelivery.STATUS_PENDING);
        assertThat(failedAttempt.retryCount).isEqualTo(1);
        assertThat(failedAttempt.nextRetryAt).isAfter(Instant.now().minusSeconds(1));

        // Replaying the Kafka event (e.g. crash before offset commit) must NOT create second email delivery
        service.create(request);
        assertThat(repository.count()).isEqualTo(1);
        assertThat(emailDeliveryRepository.count()).isEqualTo(1);
        assertThat(emailService.sentCount).isEqualTo(0);

        // Restore SMTP and move retry window into the past
        emailService.shouldThrow = false;
        failedAttempt.nextRetryAt = Instant.now().minusSeconds(5);
        emailDeliveryRepository.save(failedAttempt);

        emailDeliveryService.retryPendingDeliveries();

        EmailDelivery completed = emailDeliveryRepository.findById(failedAttempt.id).orElseThrow();
        assertThat(completed.status).isEqualTo(EmailDelivery.STATUS_SENT);
        assertThat(completed.sentAt).isNotNull();
        assertThat(emailService.sentCount).isEqualTo(1);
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
        public boolean shouldThrow = false;

        public FakeEmailService() {
            super(null);
        }

        @Override
        public void sendEmail(String toEmail, String subject, String bodyHtml) {
            if (shouldThrow) {
                throw new IllegalStateException("Simulated SMTP error");
            }
            this.sentCount++;
            this.lastToEmail = toEmail;
            this.lastSubject = subject;
        }

        @Override
        public boolean sendEmailSync(String toEmail, String subject, String bodyHtml) {
            if (shouldThrow) {
                throw new IllegalStateException("Simulated SMTP error");
            }
            this.sentCount++;
            this.lastToEmail = toEmail;
            this.lastSubject = subject;
            return true;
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
        @Override
        @SuppressWarnings("unchecked")
        public <S extends Notification> S insert(S entity) {
            if (entity.id != null && storage.containsKey(entity.id)) {
                throw new DuplicateKeyException("Duplicate notification key: " + entity.id);
            }
            return save(entity);
        }
        @Override public <S extends Notification> List<S> insert(Iterable<S> entities) { return List.of(); }
        @Override public <S extends Notification> Optional<S> findOne(org.springframework.data.domain.Example<S> example) { return Optional.empty(); }
        @Override public <S extends Notification> List<S> findAll(org.springframework.data.domain.Example<S> example) { return List.of(); }
        @Override public <S extends Notification> List<S> findAll(org.springframework.data.domain.Example<S> example, org.springframework.data.domain.Sort sort) { return List.of(); }
        @Override public <S extends Notification> Page<S> findAll(org.springframework.data.domain.Example<S> example, Pageable pageable) { return null; }
        @Override public <S extends Notification> long count(org.springframework.data.domain.Example<S> example) { return 0; }
        @Override public <S extends Notification> boolean exists(org.springframework.data.domain.Example<S> example) { return false; }
        @Override public <S extends Notification, R> R findBy(org.springframework.data.domain.Example<S> example, java.util.function.Function<org.springframework.data.repository.query.FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
    }

    private static class FakeEmailDeliveryRepository implements EmailDeliveryRepository {
        private final Map<String, EmailDelivery> storage = new LinkedHashMap<>();

        @Override
        public long countByStatus(String status) {
            return storage.values().stream().filter(d -> status.equals(d.status)).count();
        }

        @Override
        public List<EmailDelivery> findByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
                String status, Instant now, Pageable pageable) {
            return storage.values().stream()
                    .filter(d -> status.equals(d.status) && d.nextRetryAt != null && !d.nextRetryAt.isAfter(now))
                    .limit(pageable.getPageSize())
                    .toList();
        }

        @Override
        public <S extends EmailDelivery> S save(S entity) {
            if (entity.id == null) {
                entity.id = UUID.randomUUID().toString();
            }
            storage.put(entity.id, entity);
            return entity;
        }

        @Override
        public <S extends EmailDelivery> S insert(S entity) {
            if (entity.id != null && storage.containsKey(entity.id)) {
                throw new DuplicateKeyException("Duplicate email delivery key: " + entity.id);
            }
            return save(entity);
        }

        @Override public <S extends EmailDelivery> List<S> insert(Iterable<S> entities) { return saveAll(entities); }
        @Override public <S extends EmailDelivery> List<S> saveAll(Iterable<S> entities) {
            List<S> res = new ArrayList<>();
            for (S e : entities) res.add(save(e));
            return res;
        }
        @Override public Optional<EmailDelivery> findById(String s) { return Optional.ofNullable(storage.get(s)); }
        @Override public boolean existsById(String s) { return storage.containsKey(s); }
        @Override public List<EmailDelivery> findAll() { return new ArrayList<>(storage.values()); }
        @Override public List<EmailDelivery> findAllById(Iterable<String> strings) { return List.of(); }
        @Override public long count() { return storage.size(); }
        @Override public void deleteById(String s) { storage.remove(s); }
        @Override public void delete(EmailDelivery entity) { storage.remove(entity.id); }
        @Override public void deleteAllById(Iterable<? extends String> strings) {}
        @Override public void deleteAll(Iterable<? extends EmailDelivery> entities) {}
        @Override public void deleteAll() { storage.clear(); }
        @Override public List<EmailDelivery> findAll(org.springframework.data.domain.Sort sort) { return findAll(); }
        @Override public Page<EmailDelivery> findAll(Pageable pageable) { return Page.empty(); }
        @Override public <S extends EmailDelivery> Optional<S> findOne(org.springframework.data.domain.Example<S> example) { return Optional.empty(); }
        @Override public <S extends EmailDelivery> List<S> findAll(org.springframework.data.domain.Example<S> example) { return List.of(); }
        @Override public <S extends EmailDelivery> List<S> findAll(org.springframework.data.domain.Example<S> example, org.springframework.data.domain.Sort sort) { return List.of(); }
        @Override public <S extends EmailDelivery> Page<S> findAll(org.springframework.data.domain.Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends EmailDelivery> long count(org.springframework.data.domain.Example<S> example) { return 0; }
        @Override public <S extends EmailDelivery> boolean exists(org.springframework.data.domain.Example<S> example) { return false; }
        @Override public <S extends EmailDelivery, R> R findBy(org.springframework.data.domain.Example<S> example, java.util.function.Function<org.springframework.data.repository.query.FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
    }
}

