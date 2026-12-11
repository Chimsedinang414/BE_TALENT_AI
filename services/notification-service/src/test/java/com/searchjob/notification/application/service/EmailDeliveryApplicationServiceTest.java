package com.searchjob.notification.application.service;

import com.searchjob.notification.domain.port.out.EmailDeliveryRepositoryPort;
import com.searchjob.notification.domain.port.out.EmailSenderPort;
import com.searchjob.notification.entity.EmailDelivery;
import com.searchjob.notification.entity.Notification;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class EmailDeliveryApplicationServiceTest {
    @Test
    void interview_mail_is_due_immediately_and_replay_does_not_enqueue_twice() {
        FakeRepository repository = new FakeRepository();
        var sender = org.mockito.Mockito.mock(EmailSenderPort.class);
        var service = new EmailDeliveryApplicationService(repository, sender, null, 5, 15, null, null);
        for (String type : List.of("interview_invited", "interview_updated", "interview_cancelled")) {
            var notification = notification(type, type, "Interview");
            var delivery = service.enqueueAndDispatch(notification, type);
            assertThat(delivery.nextRetryAt).isBeforeOrEqualTo(Instant.now());
            assertThat(service.enqueueAndDispatch(notification, type).id).isEqualTo(delivery.id);
        }
        assertThat(repository.deliveries).hasSize(3);
        org.mockito.Mockito.verifyNoInteractions(sender);
    }

    @Test
    void groups_due_deliveries_by_recipient_and_type() {
        FakeRepository repository = new FakeRepository();
        List<String> sentSubjects = new ArrayList<>();
        EmailSenderPort sender = new EmailSenderPort() {
            @Override public void sendEmail(String email, String subject, String html) { sentSubjects.add(subject); }
            @Override public boolean sendEmailSync(String email, String subject, String html) {
                sentSubjects.add(subject);
                return true;
            }
        };
        EmailDeliveryApplicationService service = new EmailDeliveryApplicationService(
                repository, sender, null, 5, 15, null, null);
        Notification first = notification("evt-1", "application_submitted", "First");
        Notification second = notification("evt-2", "application_submitted", "Second");

        service.enqueueAndDispatch(first, "evt-1:application_submitted");
        service.enqueueAndDispatch(second, "evt-2:application_submitted");
        assertThat(sentSubjects).isEmpty();

        repository.deliveries.values().forEach(delivery -> delivery.nextRetryAt = Instant.now().minusSeconds(1));
        service.retryPendingDeliveries();

        assertThat(sentSubjects).containsExactly("TalentAI: 2 cập nhật mới");
        assertThat(repository.deliveries.values()).allMatch(delivery -> EmailDelivery.STATUS_SENT.equals(delivery.status));
    }

    private static Notification notification(String id, String type, String subject) {
        Notification notification = new Notification();
        notification.id = id;
        notification.recipientId = "user-1";
        notification.recipientEmail = "reader@example.com";
        notification.type = type;
        notification.subject = subject;
        notification.body = "Body";
        notification.createdAt = Instant.now();
        return notification;
    }

    private static class FakeRepository implements EmailDeliveryRepositoryPort {
        private final Map<String, EmailDelivery> deliveries = new LinkedHashMap<>();

        @Override public EmailDelivery insert(EmailDelivery delivery) {
            if (deliveries.containsKey(delivery.id)) throw new org.springframework.dao.DuplicateKeyException("duplicate");
            deliveries.put(delivery.id, delivery);
            return delivery;
        }
        @Override public EmailDelivery save(EmailDelivery delivery) { deliveries.put(delivery.id, delivery); return delivery; }
        @Override public Optional<EmailDelivery> findById(String id) { return Optional.ofNullable(deliveries.get(id)); }
        @Override public List<EmailDelivery> findByStatusAndNextRetryAtLessThanEqual(String status, Instant now, Pageable pageable) {
            return deliveries.values().stream().filter(d -> status.equals(d.status) && !d.nextRetryAt.isAfter(now)).toList();
        }
        @Override public EmailDelivery claimForSending(String id) {
            EmailDelivery delivery = deliveries.get(id);
            if (delivery == null || !EmailDelivery.STATUS_PENDING.equals(delivery.status)) return null;
            delivery.status = EmailDelivery.STATUS_SENDING;
            return delivery;
        }
    }
}
