package com.searchjob.application.infrastructure.messaging;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class ApplicationOutboxPublisher {

    public record OutboxEnqueuedEvent() {}

    record RetryPolicy(long initialDelayMs, long maxDelayMs, int maxAttempts) {
        static final long DEFAULT_INITIAL_DELAY_MS = 2_000L;
        static final long DEFAULT_MAX_DELAY_MS = 30_000L;
        static final int DEFAULT_MAX_ATTEMPTS = 5;

        RetryPolicy {
            if (initialDelayMs <= 0 || maxDelayMs < initialDelayMs || maxAttempts < 0) {
                throw new IllegalArgumentException("Invalid outbox retry policy");
            }
        }

        long delayForAttempt(int attempt) {
            int shift = Math.min(Math.max(attempt - 1, 0), 30);
            long candidate = initialDelayMs * (1L << shift);
            return candidate <= 0 ? maxDelayMs : Math.min(candidate, maxDelayMs);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(ApplicationOutboxPublisher.class);
    private static final int BATCH_SIZE = 50;

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final RetryPolicy retryPolicy;
    private final ScheduledExecutorService relayExecutor;
    private final Object publishMonitor = new Object();
    private final RecruiterEventEnricher recruiterEvents;
    private final AtomicBoolean triggerQueued = new AtomicBoolean(false);
    private final AtomicBoolean retryScheduled = new AtomicBoolean(false);
    private int consecutiveFailureCycles = 0;

    @Autowired
    public ApplicationOutboxPublisher(
            JdbcTemplate jdbc,
            KafkaTemplate<String, String> kafka,
            @Value("${application.kafka.topic:searchjob.application.events}") String topic,
            @Value("${application.outbox.retry-initial-delay-ms:2000}") long retryInitialDelayMs,
            @Value("${application.outbox.retry-max-delay-ms:30000}") long retryMaxDelayMs,
            @Value("${application.outbox.max-fast-retry-attempts:5}") int maxFastRetryAttempts,
            RecruiterEventEnricher recruiterEvents) {
        this(jdbc, kafka, topic,
                new RetryPolicy(retryInitialDelayMs, retryMaxDelayMs, maxFastRetryAttempts),
                createRelayExecutor(), recruiterEvents);
    }

    ApplicationOutboxPublisher(
            JdbcTemplate jdbc,
            KafkaTemplate<String, String> kafka,
            String topic,
            RetryPolicy retryPolicy,
            ScheduledExecutorService relayExecutor, RecruiterEventEnricher recruiterEvents) {
        this.recruiterEvents = recruiterEvents;
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.topic = topic;
        this.retryPolicy = retryPolicy;
        this.relayExecutor = relayExecutor;
    }

    private static ScheduledExecutorService createRelayExecutor() {
        return Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "application-outbox-relay");
            thread.setDaemon(true);
            return thread;
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOutboxEnqueued(OutboxEnqueuedEvent ignored) {
        if (!triggerQueued.compareAndSet(false, true)) {
            return;
        }
        try {
            relayExecutor.execute(() -> {
                triggerQueued.set(false);
                publishPending();
            });
        } catch (RejectedExecutionException ex) {
            triggerQueued.set(false);
            log.warn("stage=relay_rejected reason=executor_shutdown");
        }
    }

    @Scheduled(fixedDelayString = "${application.outbox.poll-interval-ms:600000}")
    public void publishPending() {
        synchronized (publishMonitor) {
            List<OutboxRow> rows = fetchPendingRows();
            if (rows.isEmpty()) {
                consecutiveFailureCycles = 0;
                return;
            }

            boolean hasFailure = false;
            for (OutboxRow row : rows) {
                if (!publishRow(row)) {
                    hasFailure = true;
                }
            }

            if (hasFailure) {
                scheduleFastRetryIfAllowed();
            } else {
                consecutiveFailureCycles = 0;
            }
        }
    }

    private List<OutboxRow> fetchPendingRows() {
        return jdbc.query("""
                SELECT id, aggregate_id, payload::text, payload->>'event_id' AS event_id
                FROM application.outbox
                WHERE published_at IS NULL
                ORDER BY id
                LIMIT ?
                """,
                (rs, rowNum) -> new OutboxRow(
                        rs.getLong("id"),
                        rs.getString("aggregate_id"),
                        rs.getString("payload"),
                        rs.getString("event_id")),
                BATCH_SIZE);
    }

    private boolean publishRow(OutboxRow row) {
        try {
            kafka.send(topic, row.aggregateId(), recruiterEvents.enrich(row.payload())).get();
            jdbc.update("UPDATE application.outbox SET published_at = now() WHERE id = ? AND published_at IS NULL",
                    row.id());
            log.info("stage=published event_id={} application_id={} outbox_id={} topic={}",
                    row.eventId(), row.aggregateId(), row.id(), topic);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            recordPublishFailure(row, e);
            return false;
        } catch (Exception e) {
            recordPublishFailure(row, e);
            return false;
        }
    }

    private void recordPublishFailure(OutboxRow row, Exception error) {
        jdbc.update("UPDATE application.outbox SET retry_count = retry_count + 1 WHERE id = ?", row.id());
        log.error("stage=publish_failed event_id={} application_id={} outbox_id={} topic={}",
                row.eventId(), row.aggregateId(), row.id(), topic, error);
    }

    // Retry transient Kafka failures quickly with bounded backoff so real-time consumers (e.g. interview chat)
    // do not wait for the long fallback poll interval, while prolonged outages still fall back to idle-friendly polling.
    private void scheduleFastRetryIfAllowed() {
        consecutiveFailureCycles++;
        if (consecutiveFailureCycles > retryPolicy.maxAttempts()) {
            log.warn("stage=fast_retry_exhausted attempts={} next=scheduled_poll", retryPolicy.maxAttempts());
            return;
        }
        if (!retryScheduled.compareAndSet(false, true)) {
            return;
        }
        long delayMs = retryPolicy.delayForAttempt(consecutiveFailureCycles);
        try {
            relayExecutor.schedule(() -> {
                retryScheduled.set(false);
                publishPending();
            }, delayMs, TimeUnit.MILLISECONDS);
            log.warn("stage=fast_retry_scheduled attempt={} delay_ms={}", consecutiveFailureCycles, delayMs);
        } catch (RejectedExecutionException ex) {
            retryScheduled.set(false);
            log.warn("stage=fast_retry_rejected reason=executor_shutdown");
        }
    }

    @PreDestroy
    public void shutdownRelayExecutor() {
        relayExecutor.shutdownNow();
    }

    private record OutboxRow(long id, String aggregateId, String payload, String eventId) {}
}
