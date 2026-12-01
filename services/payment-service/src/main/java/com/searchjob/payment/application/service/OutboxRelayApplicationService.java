package com.searchjob.payment.application.service;

import com.searchjob.payment.application.port.in.ProcessOutboxUseCase;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.application.port.out.PaymentEventPublisherPort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.domain.model.OutboxEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Pure application service relaying unpublished outbox events synchronously inside a single
 * SKIP LOCKED transaction batch, routing permanently failing events to a DLQ, and cleaning up old rows.
 */
public class OutboxRelayApplicationService implements ProcessOutboxUseCase {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayApplicationService.class);
    private static final int DEFAULT_MAX_RETRIES = 5;
    private static final int DEFAULT_RETENTION_DAYS = 30;
    private static final long PUBLISH_TIMEOUT_SECONDS = 5L;
    private static final int MAX_ERROR_LENGTH = 500;

    private final OutboxPersistencePort outboxRepository;
    private final PaymentEventPublisherPort eventPublisher;
    private final TransactionPort transactionPort;
    private final int maxRetries;
    private final int retentionDays;

    public OutboxRelayApplicationService(OutboxPersistencePort outboxRepository,
                                         PaymentEventPublisherPort eventPublisher,
                                         TransactionPort transactionPort) {
        this(outboxRepository, eventPublisher, transactionPort, DEFAULT_MAX_RETRIES, DEFAULT_RETENTION_DAYS);
    }

    public OutboxRelayApplicationService(OutboxPersistencePort outboxRepository,
                                         PaymentEventPublisherPort eventPublisher,
                                         TransactionPort transactionPort,
                                         int maxRetries,
                                         int retentionDays) {
        this.outboxRepository = outboxRepository;
        this.eventPublisher = eventPublisher;
        this.transactionPort = transactionPort != null ? transactionPort : TransactionPort.direct();
        this.maxRetries = Math.max(1, maxRetries);
        this.retentionDays = Math.max(1, retentionDays);
    }

    @Override
    public void processPendingOutboxEvents() {
        transactionPort.inTransaction(() -> {
            List<OutboxEvent> events = outboxRepository.findUnpublishedEvents();
            if (events.isEmpty()) {
                return 0;
            }
            log.debug("Found {} unpublished outbox events to publish", events.size());
            for (OutboxEvent event : events) {
                dispatchSingleEvent(event);
            }
            return events.size();
        });
    }

    @Override
    public void cleanupPublishedOutboxEvents() {
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        int deleted = transactionPort.inTransaction(() -> outboxRepository.deletePublishedBefore(cutoff));
        if (deleted > 0) {
            log.info("Cleaned up {} published payment outbox rows older than {} days", deleted, retentionDays);
        }
    }

    private void dispatchSingleEvent(OutboxEvent event) {
        if (event.hasReachedMaxRetries(maxRetries)) {
            moveToDlq(event, "Exceeded max outbox retry limit (" + maxRetries + ")");
            return;
        }
        try {
            CompletableFuture<Void> future = eventPublisher.publish(event.getAggregateId(), event.getPayload());
            if (future != null) {
                future.get(PUBLISH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            event.markPublished(Instant.now());
            outboxRepository.saveOutboxEvent(event);
            log.info("Successfully published outbox event {}", event.getId());
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            handlePublishFailure(event, ie);
        } catch (Exception ex) {
            handlePublishFailure(event, ex);
        }
    }

    private void handlePublishFailure(OutboxEvent event, Exception ex) {
        String errorMessage = truncateError(ex.getMessage());
        log.error("Failed to publish outbox event {}: {}", event.getId(), errorMessage, ex);
        event.recordFailure(errorMessage);
        if (event.hasReachedMaxRetries(maxRetries)) {
            moveToDlq(event, errorMessage);
        } else {
            outboxRepository.saveOutboxEvent(event);
        }
    }

    private void moveToDlq(OutboxEvent event, String errorMessage) {
        String truncated = truncateError(errorMessage);
        try {
            CompletableFuture<Void> dlqFuture = eventPublisher.publishDlq(event.getAggregateId(), event.getPayload());
            if (dlqFuture != null) {
                dlqFuture.get(PUBLISH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            event.markDeadLettered(Instant.now(), truncated);
            outboxRepository.saveOutboxEvent(event);
            log.error("Moved payment outbox event {} (aggregateId={}) to DLQ after {} attempts: {}",
                    event.getId(), event.getAggregateId(), event.getRetryCount(), truncated);
        } catch (Exception dlqEx) {
            event.setLastError(truncateError("DLQ publish failed: " + dlqEx.getMessage() + " | root=" + truncated));
            outboxRepository.saveOutboxEvent(event);
            log.error("Failed to route outbox event {} to DLQ: {}", event.getId(), dlqEx.getMessage(), dlqEx);
        }
    }

    private static String truncateError(String message) {
        if (message == null || message.isBlank()) {
            return "Unknown outbox publish error";
        }
        return message.length() > MAX_ERROR_LENGTH ? message.substring(0, MAX_ERROR_LENGTH) : message;
    }
}
