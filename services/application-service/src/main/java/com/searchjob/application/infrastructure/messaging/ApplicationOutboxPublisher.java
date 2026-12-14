package com.searchjob.application.infrastructure.messaging;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class ApplicationOutboxPublisher {

    public record OutboxEnqueuedEvent() {}

    private static final Logger log = LoggerFactory.getLogger(ApplicationOutboxPublisher.class);
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final Object publishMonitor = new Object();
    private final AtomicBoolean triggerQueued = new AtomicBoolean(false);
    private final ExecutorService relayExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "application-outbox-relay");
        thread.setDaemon(true);
        return thread;
    });

    public ApplicationOutboxPublisher(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka,
            @Value("${application.kafka.topic:searchjob.application.events}") String topic) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.topic = topic;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOutboxEnqueued(OutboxEnqueuedEvent ignored) {
        if (triggerQueued.compareAndSet(false, true)) {
            relayExecutor.execute(() -> {
                triggerQueued.set(false);
                publishPending();
            });
        }
    }

    @Scheduled(fixedDelayString = "${application.outbox.poll-interval-ms:600000}")
    public void publishPending() {
        synchronized (publishMonitor) {
            List<OutboxRow> rows = jdbc.query("""
                    SELECT id, aggregate_id, payload::text, payload->>'event_id' AS event_id
                    FROM application.outbox
                    WHERE published_at IS NULL
                    ORDER BY id
                    LIMIT 50
                    """, (rs, rowNum) -> new OutboxRow(rs.getLong("id"), rs.getString("aggregate_id"), rs.getString("payload"), rs.getString("event_id")));

            for (OutboxRow row : rows) {
                try {
                    kafka.send(topic, row.aggregateId(), row.payload()).get();
                    jdbc.update("UPDATE application.outbox SET published_at = now() WHERE id = ? AND published_at IS NULL", row.id());
                    log.info("stage=published event_id={} application_id={} outbox_id={} topic={}", row.eventId(), row.aggregateId(), row.id(), topic);
                } catch (Exception e) {
                    jdbc.update("UPDATE application.outbox SET retry_count = retry_count + 1 WHERE id = ?", row.id());
                    log.error("stage=publish_failed event_id={} application_id={} outbox_id={} topic={}", row.eventId(), row.aggregateId(), row.id(), topic, e);
                }
            }
        }
    }

    @PreDestroy
    public void shutdownRelayExecutor() {
        relayExecutor.shutdownNow();
    }

    private record OutboxRow(long id, String aggregateId, String payload, String eventId) {}
}
