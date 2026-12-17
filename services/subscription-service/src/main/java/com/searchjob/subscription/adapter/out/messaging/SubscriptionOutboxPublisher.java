package com.searchjob.subscription.adapter.out.messaging;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@ConditionalOnProperty(name = "subscription.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SubscriptionOutboxPublisher {

    public record OutboxEnqueuedEvent() {}

    private static final Logger log = LoggerFactory.getLogger(SubscriptionOutboxPublisher.class);
    private static final long SEND_TIMEOUT_SECONDS = 5L;

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate transactionTemplate;
    private final String topic;
    private final String dlqTopic;
    private final int maxRetries;
    private final int retentionDays;
    private final Object publishMonitor = new Object();
    private final AtomicBoolean triggerQueued = new AtomicBoolean(false);
    private final ExecutorService relayExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "subscription-outbox-relay");
        thread.setDaemon(true);
        return thread;
    });

    public SubscriptionOutboxPublisher(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka,
            @Value("${subscription.kafka.subscription-topic:searchjob.subscription.events}") String topic) {
        this(jdbc, kafka, null, topic, topic + ".DLQ", 5, 30);
    }

    @Autowired
    public SubscriptionOutboxPublisher(
            JdbcTemplate jdbc,
            KafkaTemplate<String, String> kafka,
            @Autowired(required = false) PlatformTransactionManager transactionManager,
            @Value("${subscription.kafka.subscription-topic:searchjob.subscription.events}") String topic,
            @Value("${subscription.kafka.subscription-dlq-topic:searchjob.subscription.events.DLQ}") String dlqTopic,
            @Value("${subscription.outbox.max-retries:5}") int maxRetries,
            @Value("${subscription.outbox.retention-days:30}") int retentionDays) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
        this.topic = topic;
        this.dlqTopic = dlqTopic;
        this.maxRetries = Math.max(1, maxRetries);
        this.retentionDays = Math.max(1, retentionDays);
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

    @Scheduled(fixedDelayString = "${subscription.outbox.poll-interval-ms:600000}")
    public void publishPending() {
        synchronized (publishMonitor) {
            if (transactionTemplate != null) {
                transactionTemplate.executeWithoutResult(status -> processBatch());
            } else {
                processBatch();
            }
        }
    }

    private void processBatch() {
        List<OutboxRow> rows = jdbc.query("""
                SELECT id, aggregate_id, payload::text, retry_count, event_type
                FROM subscription.outbox
                WHERE published_at IS NULL AND dead_lettered_at IS NULL
                ORDER BY id
                LIMIT 50
                FOR UPDATE SKIP LOCKED
                """, (rs, rowNum) -> new OutboxRow(
                rs.getLong("id"),
                rs.getString("aggregate_id"),
                rs.getString("payload"),
                rs.getInt("retry_count"),rs.getString("event_type")));

        for (OutboxRow row : rows) {
            if (row.retryCount() >= maxRetries && !row.eventType().startsWith("hot_post.")) {
                routeToDlq(row, "Exceeded max outbox publish retries (" + maxRetries + ")");
                continue;
            }
            try {
                kafka.send(topic, row.aggregateId(), row.payload()).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                jdbc.update("UPDATE subscription.outbox SET published_at = now() WHERE id = ? AND published_at IS NULL",
                        row.id());
            } catch (Exception e) {
                int nextRetry = row.retryCount() + 1;
                String errMsg = truncateError(e.getMessage());
                if (nextRetry >= maxRetries && !row.eventType().startsWith("hot_post.")) {
                    jdbc.update("UPDATE subscription.outbox SET retry_count = ?, last_error = ? WHERE id = ?",
                            nextRetry, errMsg, row.id());
                    routeToDlq(row, errMsg);
                } else {
                    jdbc.update("UPDATE subscription.outbox SET retry_count = ?, last_error = ? WHERE id = ?",
                            nextRetry, errMsg, row.id());
                }
                log.error("Could not publish subscription outbox event {} to {}", row.id(), topic, e);
            }
        }
    }

    private void routeToDlq(OutboxRow row, String reason) {
        try {
            kafka.send(dlqTopic, row.aggregateId(), row.payload()).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            jdbc.update("""
                    UPDATE subscription.outbox
                    SET dead_lettered_at = now(), last_error = ?
                    WHERE id = ?
                    """, truncateError(reason), row.id());
            log.warn("Moved subscription outbox event {} to DLQ {}", row.id(), dlqTopic);
        } catch (Exception dlqEx) {
            log.error("Failed to send subscription outbox event {} to DLQ {}", row.id(), dlqTopic, dlqEx);
            jdbc.update("UPDATE subscription.outbox SET dead_lettered_at = now(), last_error = ? WHERE id = ?",
                    truncateError("DLQ publish failed: " + dlqEx.getMessage()), row.id());
        }
    }

    @Scheduled(cron = "${subscription.outbox.cleanup-cron:0 30 3 * * *}")
    public void cleanupPublishedOutbox() {
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        int deleted = jdbc.update(
                "DELETE FROM subscription.outbox WHERE published_at IS NOT NULL AND published_at < ?",
                Timestamp.from(cutoff));
        if (deleted > 0) {
            log.info("Purged {} published subscription outbox rows older than {} days", deleted, retentionDays);
        }
    }

    @PreDestroy
    public void shutdownRelayExecutor() {
        relayExecutor.shutdownNow();
    }

    private static String truncateError(String message) {
        if (message == null) {
            return "Unknown error";
        }
        return message.length() > 1000 ? message.substring(0, 1000) : message;
    }

    private record OutboxRow(long id, String aggregateId, String payload, int retryCount, String eventType) {}
}
