package com.searchjob.company.adapter.out.messaging;

import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class CompanyOutboxPublisher {

    public record OutboxEnqueuedEvent() {}

    private static final Logger log = LoggerFactory.getLogger(CompanyOutboxPublisher.class);
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final Object publishMonitor = new Object();
    private final AtomicBoolean triggerQueued = new AtomicBoolean(false);
    private final ExecutorService relayExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "company-outbox-relay");
        thread.setDaemon(true);
        return thread;
    });

    public CompanyOutboxPublisher(
            JdbcTemplate jdbc,
            @org.springframework.beans.factory.annotation.Autowired(required = false) KafkaTemplate<String, String> kafka,
            @Value("${company.kafka.topic:searchjob.company.events}") String topic) {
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

    @Scheduled(fixedDelayString = "${company.outbox.poll-interval-ms:600000}")
    public void publishPending() {
        if (kafka == null) {
            return;
        }
        synchronized (publishMonitor) {
            List<OutboxRow> rows = jdbc.query("""
                    SELECT id, aggregate_id, payload::text FROM company.outbox
                    WHERE published_at IS NULL ORDER BY id LIMIT 50
                    """, (rs, rowNum) -> new OutboxRow(rs.getLong("id"), rs.getString("aggregate_id"), rs.getString("payload")));
            for (OutboxRow row : rows) {
                try {
                    kafka.send(topic, row.aggregateId(), row.payload()).get();
                    jdbc.update("UPDATE company.outbox SET published_at = now() WHERE id = ? AND published_at IS NULL", row.id());
                } catch (Exception e) {
                    jdbc.update("UPDATE company.outbox SET retry_count = retry_count + 1 WHERE id = ?", row.id());
                    log.error("Could not publish company outbox event {} to {}", row.id(), topic, e);
                }
            }
        }
    }

    @PreDestroy
    public void shutdownRelayExecutor() {
        relayExecutor.shutdownNow();
    }

    private record OutboxRow(long id, String aggregateId, String payload) {}
}
