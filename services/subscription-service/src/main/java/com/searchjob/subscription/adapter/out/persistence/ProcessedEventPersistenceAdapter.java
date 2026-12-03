package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.adapter.out.persistence.repository.ProcessedEventRepository;
import com.searchjob.subscription.application.port.out.ProcessedEventRepositoryPort;
import com.searchjob.subscription.domain.model.ProcessedEvent;

import java.util.Optional;

/**
 * Outbound persistence adapter for idempotency store.
 */
public class ProcessedEventPersistenceAdapter implements ProcessedEventRepositoryPort {

    private final ProcessedEventRepository processedEventRepository;

    public ProcessedEventPersistenceAdapter(ProcessedEventRepository processedEventRepository) {
        this.processedEventRepository = processedEventRepository;
    }

    @Override
    public boolean existsByEventKey(String eventKey) {
        return processedEventRepository.existsById(eventKey);
    }

    @Override
    public Optional<ProcessedEvent> findByEventKey(String eventKey) {
        return processedEventRepository.findById(eventKey).map(SubscriptionPersistenceMapper::toDomain);
    }

    @Override
    public ProcessedEvent save(ProcessedEvent event) {
        return SubscriptionPersistenceMapper.toDomain(
                processedEventRepository.saveAndFlush(SubscriptionPersistenceMapper.toEntity(event)));
    }
}
