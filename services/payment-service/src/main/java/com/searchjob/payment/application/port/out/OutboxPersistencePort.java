package com.searchjob.payment.application.port.out;

import com.searchjob.payment.domain.model.OutboxEvent;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Outbound persistence port for transactional outbox events. */
public interface OutboxPersistencePort {

    List<OutboxEvent> findUnpublishedEvents();

    Optional<OutboxEvent> findOutboxEventById(Long id);

    OutboxEvent saveOutboxEvent(OutboxEvent event);

    default int deletePublishedBefore(Instant cutoff) {
        return 0;
    }
}
