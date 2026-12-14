package com.searchjob.auth.adapter.out.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.auth.adapter.out.persistence.entity.AuthOutboxJpaEntity;
import com.searchjob.auth.adapter.out.persistence.repository.AuthOutboxJpaRepository;
import com.searchjob.auth.application.port.out.TokenProviderPort;
import com.searchjob.auth.application.port.out.TokenRevocationPort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Relays unpublished {@code auth.outbox} domain events immediately after transaction commit,
 * backed by a low-frequency fallback poll so serverless databases can auto-suspend when idle.
 */
@Component
@ConditionalOnProperty(name = "auth.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class AuthOutboxPublisher {

    public record OutboxEnqueuedEvent() {}

    private static final Logger log = LoggerFactory.getLogger(AuthOutboxPublisher.class);
    private static final int BATCH_SIZE = 50;
    private static final long REVOCATION_TTL_BUFFER_SECONDS = 60L;

    private final AuthOutboxJpaRepository outboxRepository;
    private final UserPersistencePort userPort;
    private final TokenRevocationPort tokenRevocationPort;
    private final TokenProviderPort tokenProviderPort;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final String topic;
    private final Object publishMonitor = new Object();
    private final AtomicBoolean triggerQueued = new AtomicBoolean(false);
    private final ExecutorService relayExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "auth-outbox-relay");
        thread.setDaemon(true);
        return thread;
    });

    public AuthOutboxPublisher(
            AuthOutboxJpaRepository outboxRepository,
            UserPersistencePort userPort,
            TokenRevocationPort tokenRevocationPort,
            TokenProviderPort tokenProviderPort,
            KafkaTemplate<String, String> kafkaTemplate,
            ObjectMapper objectMapper,
            String topic) {
        this(outboxRepository, userPort, tokenRevocationPort, tokenProviderPort,
                kafkaTemplate, objectMapper, null, topic);
    }

    @Autowired
    public AuthOutboxPublisher(
            AuthOutboxJpaRepository outboxRepository,
            UserPersistencePort userPort,
            TokenRevocationPort tokenRevocationPort,
            TokenProviderPort tokenProviderPort,
            @Autowired(required = false) KafkaTemplate<String, String> kafkaTemplate,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Autowired(required = false) PlatformTransactionManager transactionManager,
            @Value("${auth.kafka.topic:auth-events}") String topic) {
        this.outboxRepository = outboxRepository;
        this.userPort = userPort;
        this.tokenRevocationPort = tokenRevocationPort;
        this.tokenProviderPort = tokenProviderPort;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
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

    @Scheduled(fixedDelayString = "${auth.outbox.poll-interval-ms:600000}")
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
        List<AuthOutboxJpaEntity> pending = outboxRepository.findByPublishedAtIsNullOrderByIdAsc(
                PageRequest.of(0, BATCH_SIZE));
        for (AuthOutboxJpaEntity row : pending) {
            try {
                syncRedisRevocationIfApplicable(row);
                if (kafkaTemplate != null) {
                    String message = objectMapper.writeValueAsString(Map.of(
                            "event_type", row.getEventType(),
                            "aggregate_type", row.getAggregateType(),
                            "aggregate_id", row.getAggregateId(),
                            "timestamp", row.getCreatedAt().toString(),
                            "payload", row.getPayload()));
                    kafkaTemplate.send(topic, row.getAggregateId(), message).get();
                }
                row.setPublishedAt(Instant.now());
                outboxRepository.save(row);
            } catch (Exception ex) {
                row.setRetryCount(row.getRetryCount() + 1);
                outboxRepository.save(row);
                log.error("[AuthOutbox] Failed to publish event id={}, type={}: {}",
                        row.getId(), row.getEventType(), ex.getMessage());
            }
        }
    }

    @PreDestroy
    public void shutdownRelayExecutor() {
        relayExecutor.shutdownNow();
    }

    private void syncRedisRevocationIfApplicable(AuthOutboxJpaEntity row) {
        if (!"UserLocked".equals(row.getEventType())
                && !"UserRolesChanged".equals(row.getEventType())
                && !"UserDeleted".equals(row.getEventType())) {
            return;
        }
        UUID userId = UUID.fromString(row.getAggregateId());
        userPort.findById(userId).ifPresent(user -> {
            if (user.getTokensValidAfter() != null) {
                long ttl = tokenProviderPort.getAccessTokenExpirationSeconds() + REVOCATION_TTL_BUFFER_SECONDS;
                tokenRevocationPort.revokeUserTokensAfter(userId, user.getTokensValidAfter(), ttl);
            }
        });
    }
}
