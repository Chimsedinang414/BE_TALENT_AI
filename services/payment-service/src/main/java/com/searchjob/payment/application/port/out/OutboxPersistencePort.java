package com.searchjob.payment.application.port.out;

import com.searchjob.payment.entity.OutboxEvent;
import java.util.List;
import java.util.Optional;

public interface OutboxPersistencePort {
    List<OutboxEvent> findUnpublishedEvents();
    Optional<OutboxEvent> findOutboxEventById(Long id);
    OutboxEvent saveOutboxEvent(OutboxEvent event);
}
