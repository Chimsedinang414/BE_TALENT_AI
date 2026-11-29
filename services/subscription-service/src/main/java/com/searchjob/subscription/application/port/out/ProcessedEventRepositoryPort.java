package com.searchjob.subscription.application.port.out;

import com.searchjob.subscription.domain.model.ProcessedEvent;

import java.util.Optional;

/**
 * Outbound port: idempotency store for inbound Kafka payment events.
 */
public interface ProcessedEventRepositoryPort {

    boolean existsByEventKey(String eventKey);

    Optional<ProcessedEvent> findByEventKey(String eventKey);

    ProcessedEvent save(ProcessedEvent event);
}
