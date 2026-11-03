package com.searchjob.payment.service;

import com.searchjob.payment.entity.OutboxEvent;
import com.searchjob.payment.repository.OutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.query.FluentQuery;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.SendResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxPollerServiceTest {

    private FakeOutboxRepository outboxRepository;
    private RecordingKafkaTemplate kafkaTemplate;
    private OutboxPollerService outboxPollerService;

    @BeforeEach
    void setUp() {
        outboxRepository = new FakeOutboxRepository();
        kafkaTemplate = new RecordingKafkaTemplate();
        outboxPollerService = new OutboxPollerService(
                outboxRepository,
                kafkaTemplate,
                "searchjob.payment.events"
        );
    }

    @Test
    @DisplayName("should publish unpublished outbox events to kafka and mark as published")
    void should_publish_unpublished_events_to_kafka_and_mark_as_published() {
        OutboxEvent event = new OutboxEvent("Order", "order-123", "payment.completed", "{\"status\":\"ok\"}");
        event.setId(1L);
        outboxRepository.save(event);

        outboxPollerService.processOutbox();

        assertThat(kafkaTemplate.sentTopics).contains("searchjob.payment.events");
        assertThat(kafkaTemplate.sentKeys).contains("order-123");
        assertThat(kafkaTemplate.sentPayloads).contains("{\"status\":\"ok\"}");
        assertThat(event.getPublishedAt()).isNotNull();
    }

    @Test
    @DisplayName("should increment retry count when kafka send fails")
    void should_increment_retry_count_when_kafka_send_fails() {
        OutboxEvent event = new OutboxEvent("Order", "order-123", "payment.completed", "{\"status\":\"ok\"}");
        event.setId(2L);
        event.setRetryCount(1);
        outboxRepository.save(event);

        kafkaTemplate.shouldFail = true;

        outboxPollerService.processOutbox();

        assertThat(event.getRetryCount()).isEqualTo(2);
        assertThat(event.getPublishedAt()).isNull();
    }

    // --- Fake Repository & Recording Kafka Template ---
    private static class FakeOutboxRepository implements OutboxRepository {
        final List<OutboxEvent> events = new ArrayList<>();

        @Override public OutboxEvent save(OutboxEvent entity) {
            events.removeIf(e -> e.getId().equals(entity.getId()));
            events.add(entity);
            return entity;
        }

        @Override public List<OutboxEvent> findUnpublishedEvents() {
            return new ArrayList<>(events.stream().filter(e -> e.getPublishedAt() == null).toList());
        }

        @Override public Optional<OutboxEvent> findById(Long aLong) {
            return events.stream().filter(e -> aLong.equals(e.getId())).findFirst();
        }

        @Override public void flush() {}
        @Override public <S extends OutboxEvent> S saveAndFlush(S entity) { return (S) save(entity); }
        @Override public <S extends OutboxEvent> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<OutboxEvent> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<Long> longs) {}
        @Override public void deleteAllInBatch() {}
        @Override public OutboxEvent getOne(Long aLong) { return null; }
        @Override public OutboxEvent getById(Long aLong) { return null; }
        @Override public OutboxEvent getReferenceById(Long aLong) { return null; }
        @Override public <S extends OutboxEvent> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends OutboxEvent> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends OutboxEvent> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends OutboxEvent> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends OutboxEvent> long count(Example<S> example) { return 0; }
        @Override public <S extends OutboxEvent> boolean exists(Example<S> example) { return false; }
        @Override public <S extends OutboxEvent, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends OutboxEvent> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public boolean existsById(Long aLong) { return false; }
        @Override public List<OutboxEvent> findAll() { return events; }
        @Override public List<OutboxEvent> findAllById(Iterable<Long> longs) { return List.of(); }
        @Override public long count() { return events.size(); }
        @Override public void deleteById(Long aLong) {}
        @Override public void delete(OutboxEvent entity) {}
        @Override public void deleteAllById(Iterable<? extends Long> longs) {}
        @Override public void deleteAll(Iterable<? extends OutboxEvent> entities) {}
        @Override public void deleteAll() { events.clear(); }
        @Override public List<OutboxEvent> findAll(Sort sort) { return events; }
        @Override public Page<OutboxEvent> findAll(Pageable pageable) { return Page.empty(); }
    }

    private static class RecordingKafkaTemplate extends KafkaTemplate<String, String> {
        final List<String> sentTopics = new ArrayList<>();
        final List<String> sentKeys = new ArrayList<>();
        final List<String> sentPayloads = new ArrayList<>();
        boolean shouldFail = false;

        public RecordingKafkaTemplate() {
            super(new DummyProducerFactory());
        }

        @Override
        public CompletableFuture<SendResult<String, String>> send(String topic, String key, String data) {
            sentTopics.add(topic);
            sentKeys.add(key);
            sentPayloads.add(data);

            if (shouldFail) {
                CompletableFuture<SendResult<String, String>> future = new CompletableFuture<>();
                future.completeExceptionally(new RuntimeException("Kafka unreachable"));
                return future;
            }
            return CompletableFuture.completedFuture(null);
        }
    }

    private static class DummyProducerFactory implements ProducerFactory<String, String> {
        @Override public org.apache.kafka.clients.producer.Producer<String, String> createProducer() { return null; }
    }
}
