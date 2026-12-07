package com.searchjob.auth.adapter.out.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.auth.adapter.out.persistence.entity.AuthOutboxJpaEntity;
import com.searchjob.auth.adapter.out.persistence.repository.AuthOutboxJpaRepository;
import com.searchjob.auth.application.port.out.TokenProviderPort;
import com.searchjob.auth.application.port.out.TokenRevocationPort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Polls {@code auth.outbox} for unpublished domain events, ensures Redis session revocation
 * for lock/role-change/delete events, and publishes events to Kafka with retry tracking.
 */
@Component
@ConditionalOnProperty(name = "auth.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class AuthOutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(AuthOutboxPublisher.class);
    private static final int BATCH_SIZE = 50;
    private static final long REVOCATION_TTL_BUFFER_SECONDS = 60L;

    private final AuthOutboxJpaRepository outboxRepository;
    private final UserPersistencePort userPort;
    private final TokenRevocationPort tokenRevocationPort;
    private final TokenProviderPort tokenProviderPort;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;

    public AuthOutboxPublisher(
            AuthOutboxJpaRepository outboxRepository,
            UserPersistencePort userPort,
            TokenRevocationPort tokenRevocationPort,
            TokenProviderPort tokenProviderPort,
            @Autowired(required = false) KafkaTemplate<String, String> kafkaTemplate,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Value("${auth.kafka.topic:auth-events}") String topic) {
        this.outboxRepository = outboxRepository;
        this.userPort = userPort;
        this.tokenRevocationPort = tokenRevocationPort;
        this.tokenProviderPort = tokenProviderPort;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
        this.topic = topic;
    }

    @Scheduled(fixedDelayString = "${auth.outbox.poll-interval-ms:1000}")
    @Transactional
    public void publishPending() {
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
