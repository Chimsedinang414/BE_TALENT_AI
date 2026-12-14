package com.searchjob.payment.adapter.out.persistence;

import com.searchjob.payment.adapter.in.scheduler.OutboxPollerScheduler;
import com.searchjob.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;
import com.searchjob.payment.adapter.out.persistence.mapper.PaymentPersistenceMapper;
import com.searchjob.payment.adapter.out.persistence.repository.OutboxJpaRepository;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.domain.model.OutboxEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Outbound persistence adapter bridging {@link OutboxPersistencePort} to Spring Data JPA. */
@Component
public class OutboxPersistenceAdapter implements OutboxPersistencePort {

    private final OutboxJpaRepository jpaRepository;
    private final PaymentPersistenceMapper mapper;
    private final ApplicationEventPublisher eventPublisher;

    public OutboxPersistenceAdapter(OutboxJpaRepository jpaRepository, PaymentPersistenceMapper mapper) {
        this(jpaRepository, mapper, null);
    }

    @Autowired
    public OutboxPersistenceAdapter(
            OutboxJpaRepository jpaRepository,
            PaymentPersistenceMapper mapper,
            @Autowired(required = false) ApplicationEventPublisher eventPublisher) {
        this.jpaRepository = jpaRepository;
        this.mapper = mapper;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public List<OutboxEvent> findUnpublishedEvents() {
        return jpaRepository.findUnpublishedEvents().stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<OutboxEvent> findOutboxEventById(Long id) {
        return jpaRepository.findById(id).map(mapper::toDomain);
    }

    @Override
    public OutboxEvent saveOutboxEvent(OutboxEvent event) {
        boolean isNewUnpublished = event.getId() == null
                && event.getPublishedAt() == null
                && !event.isDeadLettered();
        OutboxEventJpaEntity saved = jpaRepository.save(mapper.toEntity(event));
        if (isNewUnpublished && eventPublisher != null) {
            eventPublisher.publishEvent(new OutboxPollerScheduler.OutboxEnqueuedEvent());
        }
        return mapper.toDomain(saved);
    }

    @Override
    public int deletePublishedBefore(Instant cutoff) {
        return jpaRepository.deletePublishedBefore(cutoff);
    }
}
