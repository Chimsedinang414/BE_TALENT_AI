package com.searchjob.jobpostingservice.infrastructure.messaging;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

/**
 * Failed messages remain pending; a broker outage must never silently discard a quota operation.
 */
@Component
@ConditionalOnProperty(
    name = "jobs.scheduling-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class HotPostOutboxRelay {

  public record OutboxEnqueuedEvent() {}

  private static final Logger log = LoggerFactory.getLogger(HotPostOutboxRelay.class);
  private final JdbcTemplate jdbc;
  private final KafkaTemplate<Object, Object> kafka;
  private final TransactionTemplate transactions;
  private final HotPostWorkflowJdbcAdapter workflow;
  private final String topic;
  private final Object publishMonitor = new Object();
  private final AtomicBoolean triggerQueued = new AtomicBoolean(false);
  private final ExecutorService relayExecutor =
      Executors.newSingleThreadExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "hot-post-outbox-relay");
            thread.setDaemon(true);
            return thread;
          });

  public HotPostOutboxRelay(
      JdbcTemplate jdbc,
      KafkaTemplate<Object, Object> kafka,
      PlatformTransactionManager manager,
      HotPostWorkflowJdbcAdapter workflow,
      @Value("${jobs.hot-posts.request-topic:searchjob.hot-post.requests}") String topic) {
    this.jdbc = jdbc;
    this.kafka = kafka;
    this.transactions = new TransactionTemplate(manager);
    this.workflow = workflow;
    this.topic = topic;
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  public void onOutboxEnqueued(OutboxEnqueuedEvent ignored) {
    if (triggerQueued.compareAndSet(false, true)) {
      relayExecutor.execute(
          () -> {
            triggerQueued.set(false);
            publish();
          });
    }
  }

  @Scheduled(fixedDelayString = "${jobs.hot-posts.outbox-delay-ms:600000}")
  public void publish() {
    synchronized (publishMonitor) {
      transactions.executeWithoutResult(
          tx -> {
            var rows =
                jdbc.queryForList(
                    "SELECT id,company_id,payload::text AS payload FROM jobs.hot_outbox WHERE"
                        + " published_at IS NULL AND next_attempt_at<=now() ORDER BY id LIMIT 20"
                        + " FOR UPDATE SKIP LOCKED");
            for (var row : rows) {
              try {
                kafka
                    .send(topic, row.get("company_id").toString(), row.get("payload"))
                    .get(5, TimeUnit.SECONDS);
                jdbc.update(
                    "UPDATE jobs.hot_outbox SET published_at=now() WHERE id=?", row.get("id"));
              } catch (Exception ex) {
                if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                jdbc.update(
                    "UPDATE jobs.hot_outbox SET"
                        + " retry_count=retry_count+1,last_error=?,next_attempt_at=now()+interval"
                        + " '10 seconds' WHERE id=?",
                    ex.getClass().getSimpleName(),
                    row.get("id"));
                log.warn("Will retry hot-post outbox event {}", row.get("id"));
              }
            }
          });
    }
  }

  @Scheduled(
      fixedDelayString = "${jobs.hot-posts.reconcile-delay-ms:600000}",
      initialDelayString = "${jobs.hot-posts.reconcile-delay-ms:600000}")
  public void reconcile() {
    workflow.retryPending();
    workflow.expireHotFlags();
  }

  @Scheduled(cron = "${jobs.hot-posts.cleanup-cron:0 15 3 * * *}")
  public void cleanup() {
    jdbc.update("DELETE FROM jobs.hot_outbox WHERE published_at<now()-interval '30 days'");
  }

  @PreDestroy
  public void shutdownRelayExecutor() {
    relayExecutor.shutdownNow();
  }
}
