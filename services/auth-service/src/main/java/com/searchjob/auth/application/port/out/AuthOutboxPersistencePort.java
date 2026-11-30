package com.searchjob.auth.application.port.out;

import java.util.Map;
import java.util.UUID;

/** Outbound persistence port for transactional outbox events in auth.outbox. */
public interface AuthOutboxPersistencePort {

    void saveEvent(String aggregateType, UUID aggregateId, String eventType, Map<String, Object> payload);
}
