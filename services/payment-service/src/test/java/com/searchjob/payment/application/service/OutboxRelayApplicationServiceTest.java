package com.searchjob.payment.application.service;

import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.application.port.out.PaymentEventPublisherPort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.domain.model.OutboxEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxRelayApplicationServiceTest {

    private InMemoryOutboxPort outboxRepository;
    private RecordingEventPublisher eventPublisher;
    private OutboxRelayApplicationService relayService;

    @BeforeEach
    void setUp() {
        outboxRepository = new InMemoryOutboxPort();
        eventPublisher = new RecordingEventPublisher();
        relayService = new OutboxRelayApplicationService(outboxRepository, eventPublisher, TransactionPort.direct());
    }

    @Test
    @DisplayName("should publish unpublished outbox events and mark as published")
    void should_publish_unpublished_events_and_mark_as_published() {
        OutboxEvent event = new OutboxEvent("Order", "order-123", "payment.completed", "{\"status\":\"ok\"}");
        event.setId(1L);
        outboxRepository.saveOutboxEvent(event);

        relayService.processPendingOutboxEvents();

        assertThat(eventPublisher.sentKeys).contains("order-123");
        assertThat(eventPublisher.sentPayloads).contains("{\"status\":\"ok\"}");
        assertThat(event.getPublishedAt()).isNotNull();
    }

    @Test
    @DisplayName("should increment retry count when publisher fails")
    void should_increment_retry_count_when_publisher_fails() {
        OutboxEvent event = new OutboxEvent("Order", "order-123", "payment.completed", "{\"status\":\"ok\"}");
        event.setId(2L);
        event.setRetryCount(1);
        outboxRepository.saveOutboxEvent(event);

        eventPublisher.shouldFail = true;

        relayService.processPendingOutboxEvents();

        assertThat(event.getRetryCount()).isEqualTo(2);
        assertThat(event.getPublishedAt()).isNull();
    }

    @Test
    @DisplayName("should route event to DLQ when max retries is reached")
    void should_route_event_to_dlq_when_max_retries_reached() {
        OutboxRelayApplicationService strictRelay = new OutboxRelayApplicationService(
                outboxRepository, eventPublisher, TransactionPort.direct(), 3, 30);

        OutboxEvent event = new OutboxEvent("Order", "order-dlq-1", "payment.completed", "{\"order\":\"dlq\"}");
        event.setId(3L);
        event.setRetryCount(2);
        outboxRepository.saveOutboxEvent(event);

        eventPublisher.shouldFail = true;

        strictRelay.processPendingOutboxEvents();

        assertThat(event.getRetryCount()).isEqualTo(3);
        assertThat(event.getDeadLetteredAt()).isNotNull();
        assertThat(event.getLastError()).contains("Kafka unreachable");
        assertThat(eventPublisher.dlqKeys).containsExactly("order-dlq-1");
        assertThat(outboxRepository.findUnpublishedEvents()).isEmpty();
    }

    @Test
    @DisplayName("should delete published outbox events older than retention window")
    void should_cleanup_published_events_older_than_retention() {
        OutboxRelayApplicationService shortRetentionRelay = new OutboxRelayApplicationService(
                outboxRepository, eventPublisher, TransactionPort.direct(), 5, 7);

        OutboxEvent oldPublished = new OutboxEvent("Order", "ord-old", "payment.completed", "{}");
        oldPublished.setId(10L);
        oldPublished.markPublished(Instant.now().minus(10, ChronoUnit.DAYS));

        OutboxEvent recentPublished = new OutboxEvent("Order", "ord-new", "payment.completed", "{}");
        recentPublished.setId(11L);
        recentPublished.markPublished(Instant.now().minus(2, ChronoUnit.DAYS));

        outboxRepository.saveOutboxEvent(oldPublished);
        outboxRepository.saveOutboxEvent(recentPublished);

        shortRetentionRelay.cleanupPublishedOutboxEvents();

        assertThat(outboxRepository.events).extracting(OutboxEvent::getId).containsExactly(11L);
    }

    private static class InMemoryOutboxPort implements OutboxPersistencePort {
        final List<OutboxEvent> events = new ArrayList<>();

        @Override public OutboxEvent saveOutboxEvent(OutboxEvent event) {
            events.removeIf(e -> e.getId().equals(event.getId()));
            events.add(event);
            return event;
        }
        @Override public List<OutboxEvent> findUnpublishedEvents() {
            return new ArrayList<>(events.stream()
                    .filter(e -> e.getPublishedAt() == null && e.getDeadLetteredAt() == null)
                    .toList());
        }
        @Override public Optional<OutboxEvent> findOutboxEventById(Long id) {
            return events.stream().filter(e -> id.equals(e.getId())).findFirst();
        }
        @Override public int deletePublishedBefore(Instant cutoff) {
            int before = events.size();
            events.removeIf(e -> e.getPublishedAt() != null && e.getPublishedAt().isBefore(cutoff));
            return before - events.size();
        }
    }

    private static class RecordingEventPublisher implements PaymentEventPublisherPort {
        final List<String> sentKeys = new ArrayList<>();
        final List<String> sentPayloads = new ArrayList<>();
        final List<String> dlqKeys = new ArrayList<>();
        boolean shouldFail = false;

        @Override
        public CompletableFuture<Void> publish(String aggregateId, String payload) {
            sentKeys.add(aggregateId);
            sentPayloads.add(payload);
            if (shouldFail) {
                CompletableFuture<Void> failed = new CompletableFuture<>();
                failed.completeExceptionally(new RuntimeException("Kafka unreachable"));
                return failed;
            }
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> publishDlq(String aggregateId, String payload) {
            dlqKeys.add(aggregateId);
            return CompletableFuture.completedFuture(null);
        }
    }
}
