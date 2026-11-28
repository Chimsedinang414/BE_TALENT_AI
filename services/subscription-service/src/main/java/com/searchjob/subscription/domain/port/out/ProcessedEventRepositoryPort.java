package com.searchjob.subscription.domain.port.out;

import com.searchjob.subscription.entity.ProcessedEvent;

import java.util.Optional;

/**
 * Outbound port: idempotency store for inbound Kafka payment events.
 */
public interface ProcessedEventRepositoryPort {

    boolean existsByEventKey(String eventKey);

    Optional<ProcessedEvent> findByEventKey(String eventKey);

    ProcessedEvent save(ProcessedEvent event);
}
