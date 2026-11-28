package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.domain.port.out.ProcessedEventRepositoryPort;
import com.searchjob.subscription.entity.ProcessedEvent;
import com.searchjob.subscription.repository.ProcessedEventRepository;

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
        return processedEventRepository.findById(eventKey);
    }

    @Override
    public ProcessedEvent save(ProcessedEvent event) {
        return processedEventRepository.save(event);
    }
}
