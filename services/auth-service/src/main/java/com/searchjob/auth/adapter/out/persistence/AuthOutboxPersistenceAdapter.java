package com.searchjob.auth.adapter.out.persistence;

import com.searchjob.auth.adapter.out.messaging.AuthOutboxPublisher;
import com.searchjob.auth.adapter.out.persistence.entity.AuthOutboxJpaEntity;
import com.searchjob.auth.adapter.out.persistence.repository.AuthOutboxJpaRepository;
import com.searchjob.auth.application.port.out.AuthOutboxPersistencePort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** JPA adapter writing domain events to {@code auth.outbox}. */
@Component
public class AuthOutboxPersistenceAdapter implements AuthOutboxPersistencePort {

    private final AuthOutboxJpaRepository repository;
    private final ApplicationEventPublisher eventPublisher;

    public AuthOutboxPersistenceAdapter(AuthOutboxJpaRepository repository) {
        this(repository, null);
    }

    @Autowired
    public AuthOutboxPersistenceAdapter(
            AuthOutboxJpaRepository repository,
            @Autowired(required = false) ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public void saveEvent(String aggregateType, UUID aggregateId, String eventType, Map<String, Object> payload) {
        AuthOutboxJpaEntity entity = new AuthOutboxJpaEntity();
        entity.setAggregateType(aggregateType);
        entity.setAggregateId(aggregateId.toString());
        entity.setEventType(eventType);
        entity.setPayload(payload);
        entity.setCreatedAt(Instant.now());
        entity.setRetryCount(0);
        repository.save(entity);
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new AuthOutboxPublisher.OutboxEnqueuedEvent());
        }
    }
}
