package com.searchjob.payment.service;

import com.searchjob.payment.entity.OutboxEvent;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@ConditionalOnProperty(name = "payment.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPollerService {

    private static final Logger log = LoggerFactory.getLogger(OutboxPollerService.class);
    private static final int MAX_RETRIES = 5;

    private final OutboxPersistencePort outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String paymentTopic;

    public OutboxPollerService(OutboxPersistencePort outboxRepository,
                               KafkaTemplate<String, String> kafkaTemplate,
                               @Value("${payment.kafka.topic:searchjob.payment.events}") String paymentTopic) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.paymentTopic = paymentTopic;
    }

    @Scheduled(fixedDelayString = "${payment.outbox.poll-interval-ms:1000}")
    @Transactional
    public void processOutbox() {
        List<OutboxEvent> events = outboxRepository.findUnpublishedEvents();
        if (events.isEmpty()) {
            return;
        }

        log.debug("Found {} unpublished outbox events to publish", events.size());

        for (OutboxEvent event : events) {
            if (event.getRetryCount() >= MAX_RETRIES) {
                log.warn("Outbox event ID {} reached max retry limit ({}). Skipping.",
                        event.getId(), MAX_RETRIES);
                continue;
            }

            try {
                var future = kafkaTemplate.send(paymentTopic, event.getAggregateId(), event.getPayload());
                if (future != null) {
                    future.whenComplete((result, ex) -> {
                        if (ex == null) {
                            log.info("Successfully published outbox event {} to Kafka topic {}",
                                    event.getId(), paymentTopic);
                            markAsPublished(event.getId());
                        } else {
                            log.error("Failed to publish outbox event {} to Kafka", event.getId(), ex);
                            incrementRetry(event.getId());
                        }
                    });
                } else {
                    markAsPublished(event.getId());
                }
            } catch (Exception e) {
                log.error("Exception when dispatching event {} to Kafka: {}", event.getId(), e.getMessage());
                incrementRetry(event.getId());
            }
        }
    }

    @Transactional
    public void markAsPublished(Long eventId) {
        outboxRepository.findOutboxEventById(eventId).ifPresent(event -> {
            event.setPublishedAt(Instant.now());
            outboxRepository.saveOutboxEvent(event);
        });
    }

    @Transactional
    public void incrementRetry(Long eventId) {
        outboxRepository.findOutboxEventById(eventId).ifPresent(event -> {
            event.setRetryCount(event.getRetryCount() + 1);
            outboxRepository.saveOutboxEvent(event);
        });
    }
}
