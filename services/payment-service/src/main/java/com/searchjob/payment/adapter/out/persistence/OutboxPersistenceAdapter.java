package com.searchjob.payment.adapter.out.persistence;

import com.searchjob.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;
import com.searchjob.payment.adapter.out.persistence.mapper.PaymentPersistenceMapper;
import com.searchjob.payment.adapter.out.persistence.repository.OutboxJpaRepository;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.domain.model.OutboxEvent;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Outbound persistence adapter bridging {@link OutboxPersistencePort} to Spring Data JPA. */
@Component
public class OutboxPersistenceAdapter implements OutboxPersistencePort {

    private final OutboxJpaRepository jpaRepository;
    private final PaymentPersistenceMapper mapper;

    public OutboxPersistenceAdapter(OutboxJpaRepository jpaRepository, PaymentPersistenceMapper mapper) {
        this.jpaRepository = jpaRepository;
        this.mapper = mapper;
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
        OutboxEventJpaEntity saved = jpaRepository.save(mapper.toEntity(event));
        return mapper.toDomain(saved);
    }

    @Override
    public int deletePublishedBefore(Instant cutoff) {
        return jpaRepository.deletePublishedBefore(cutoff);
    }
}
